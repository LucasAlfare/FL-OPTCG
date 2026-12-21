package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.BattleId
import com.lucasalfare.floptcg.core.CardFace
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardPosition
import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.event.CardEnteredPlay
import com.lucasalfare.floptcg.event.CardLeftPlay
import com.lucasalfare.floptcg.event.CardMoved
import com.lucasalfare.floptcg.event.DonAttached
import com.lucasalfare.floptcg.event.DonRemoved
import com.lucasalfare.floptcg.event.DonReturned
import com.lucasalfare.floptcg.event.EventSnapshot
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.event.AreaLocation

private data class CardLocation(val player: PlayerId, val area: GameArea)

private sealed class DonLocation {
  data class Area(val player: PlayerId, val area: GameArea) : DonLocation()
  data class Attached(val host: CardInstanceId) : DonLocation()
}

object GameStateMutator {
  fun moveCard(
    state: GameState,
    cardId: CardInstanceId,
    toArea: AreaRef,
    position: CardPosition = CardPosition.NORMAL,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val fromLoc = findCardLocation(state, cardId)
      ?: return StateMutationResult.Impossible("Card $cardId not found")
    val card = state.cards[cardId]
      ?: return StateMutationResult.Impossible("Card $cardId missing from registry")

    val createsNewInstance = fromLoc.area in NEW_INSTANCE_SOURCE_AREAS
    val leavingField = fromLoc.area in FIELD_AREAS && toArea.area !in FIELD_AREAS
    val enteringField = fromLoc.area !in FIELD_AREAS && toArea.area in FIELD_AREAS

    var newState = state
    val events = mutableListOf<GameEvent>()

    for (donId in card.attachedDon) {
      val don = newState.dons[donId]
        ?: return StateMutationResult.Invalid(
          listOf(InvariantViolation("UNKNOWN_DON_REFERENCED", "DON $donId listed in attachedDon of $cardId but missing"))
        )
      newState = returnDonToCostAreaRested(newState, donId, don.owner)
      events += DonReturned(eventCtx(baseContext, sequence), donId, don.owner)
    }

    newState = removeCardFromArea(newState, fromLoc, cardId)

    val movedCard = card.copy(
      attachedDon = emptyList(),
      state = if (toArea.area in FIELD_AREAS) CardState.ACTIVE else null,
      face = faceForArea(toArea.area),
      playedThisTurn = false,
    )

    val finalCardId: CardInstanceId
    if (createsNewInstance) {
      finalCardId = CardInstanceId(newState.nextCardId)
      newState = newState.copy(
        cards = newState.cards - cardId + (finalCardId to movedCard.copy(id = finalCardId)),
        nextCardId = newState.nextCardId + 1,
      )
    } else {
      finalCardId = cardId
      newState = newState.copy(cards = newState.cards + (cardId to movedCard))
    }

    newState = addCardToArea(newState, toArea, finalCardId, position)

    events += CardMoved(
      eventCtx(baseContext, sequence),
      finalCardId,
      AreaLocation(fromLoc.player, fromLoc.area),
      AreaLocation(toArea.player, toArea.area),
    )
    if (leavingField) {
      events += CardLeftPlay(eventCtx(baseContext, sequence), cardId, fromLoc.area, fromLoc.player)
    }
    if (enteringField) {
      events += CardEnteredPlay(eventCtx(baseContext, sequence), finalCardId, toArea.area, toArea.player)
    }

    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, events)
  }

  fun setCardState(
    state: GameState,
    cardId: CardInstanceId,
    newCardState: CardState,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val loc = findCardLocation(state, cardId)
      ?: return StateMutationResult.Impossible("Card $cardId not found")
    if (loc.area !in setOf(GameArea.LEADER_AREA, GameArea.CHARACTER_AREA, GameArea.STAGE_AREA)) {
      return StateMutationResult.Impossible("Card $cardId is in ${loc.area}, not restable")
    }
    val card = state.cards[cardId] ?: return StateMutationResult.Impossible("Card $cardId missing")
    if (card.state == newCardState) return StateMutationResult.Success(state, emptyList())

    val newState = state.copy(cards = state.cards + (cardId to card.copy(state = newCardState)))
    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  fun setFace(
    state: GameState,
    cardId: CardInstanceId,
    newFace: CardFace,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val card = state.cards[cardId] ?: return StateMutationResult.Impossible("Card $cardId not found")
    if (card.face == newFace) return StateMutationResult.Success(state, emptyList())

    val newState = state.copy(cards = state.cards + (cardId to card.copy(face = newFace)))
    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  fun moveDon(
    state: GameState,
    donId: DonInstanceId,
    toArea: AreaRef,
    position: CardPosition = CardPosition.NORMAL,
    costAreaState: CardState = CardState.ACTIVE,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val fromLoc = findDonLocation(state, donId)
      ?: return StateMutationResult.Impossible("DON $donId not found")
    if (fromLoc is DonLocation.Attached) {
      return StateMutationResult.Impossible("DON $donId is attached; use detachDon first")
    }
    if (toArea.area !in DON_AREAS) {
      return StateMutationResult.Impossible("DON can only go to DON_DECK or COST_AREA, got ${toArea.area}")
    }

    val don = state.dons[donId] ?: return StateMutationResult.Impossible("DON $donId missing")
    var newState = removeDonFromArea(state, (fromLoc as DonLocation.Area), donId)

    val newDonState = if (toArea.area == GameArea.COST_AREA) costAreaState else null
    newState = newState.copy(dons = newState.dons + (donId to don.copy(state = newDonState)))
    newState = addDonToArea(newState, toArea, donId, position)

    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  fun attachDon(
    state: GameState,
    donId: DonInstanceId,
    hostCardId: CardInstanceId,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val donLoc = findDonLocation(state, donId)
      ?: return StateMutationResult.Impossible("DON $donId not found")
    if (donLoc is DonLocation.Attached) {
      return StateMutationResult.Impossible("DON $donId is already attached to ${donLoc.host}")
    }
    if (donLoc !is DonLocation.Area || donLoc.area != GameArea.COST_AREA) {
      return StateMutationResult.Impossible("DON $donId must be in COST_AREA to attach")
    }
    val don = state.dons[donId] ?: return StateMutationResult.Impossible("DON $donId missing")
    if (don.state != CardState.ACTIVE) {
      return StateMutationResult.Impossible("DON $donId is not ACTIVE")
    }

    val hostLoc = findCardLocation(state, hostCardId)
      ?: return StateMutationResult.Impossible("Host $hostCardId not found")
    if (hostLoc.area !in DON_ATTACHABLE_HOST_AREAS) {
      return StateMutationResult.Impossible("Host $hostCardId is in ${hostLoc.area}; DON attaches only to Leader/Character")
    }
    val host = state.cards[hostCardId] ?: return StateMutationResult.Impossible("Host $hostCardId missing")

    var newState = removeDonFromArea(state, donLoc, donId)
    newState = newState.copy(
      dons = newState.dons + (donId to don.copy(state = null)),
      cards = newState.cards + (hostCardId to host.copy(attachedDon = host.attachedDon + donId)),
    )

    val events = listOf(DonAttached(eventCtx(baseContext, sequence), donId, hostCardId))
    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, events)
  }

  fun detachDon(
    state: GameState,
    donId: DonInstanceId,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val don = state.dons[donId] ?: return StateMutationResult.Impossible("DON $donId not found")
    val hostEntry = state.cards.entries.firstOrNull { donId in it.value.attachedDon }
      ?: return StateMutationResult.Impossible("DON $donId is not attached to any host")
    val hostCardId = hostEntry.key
    val host = hostEntry.value

    var newState = state.copy(
      cards = state.cards + (hostCardId to host.copy(attachedDon = host.attachedDon - donId)),
    )
    newState = returnDonToCostAreaRested(newState, donId, don.owner)

    val events = listOf(DonRemoved(eventCtx(baseContext, sequence), donId, hostCardId))
    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, events)
  }

  fun reorderArea(
    state: GameState,
    areaRef: AreaRef,
    newOrder: List<CardInstanceId>,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    val player = state.players[areaRef.player]
      ?: return StateMutationResult.Impossible("Player ${areaRef.player} not found")
    val areaState = getArea(player, areaRef.area)
    if (newOrder.toSet() != areaState.cards.toSet() || newOrder.size != areaState.cards.size) {
      return StateMutationResult.Impossible("newOrder must be a permutation of current contents")
    }
    val newArea = areaState.copy(cards = newOrder)
    val newPlayer = setArea(player, areaRef.area, newArea)
    val newState = state.copy(players = state.players + (areaRef.player to newPlayer))

    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  fun registerCard(
    state: GameState,
    number: String,
    owner: PlayerId,
    controller: PlayerId,
    printingId: String? = null,
    toArea: AreaRef,
    position: CardPosition = CardPosition.BOTTOM,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    if (toArea.area in DON_AREAS) {
      return StateMutationResult.Impossible("Card cannot be registered in DON area ${toArea.area}")
    }
    val newId = CardInstanceId(state.nextCardId)
    val newCard = CardInstance(
      id = newId,
      number = number,
      printingId = printingId,
      owner = owner,
      controller = controller,
      state = if (toArea.area in FIELD_AREAS) CardState.ACTIVE else null,
      face = faceForArea(toArea.area),
      playedThisTurn = false,
    )
    var newState = state.copy(
      cards = state.cards + (newId to newCard),
      nextCardId = state.nextCardId + 1,
    )
    newState = addCardToArea(newState, toArea, newId, position)

    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  fun registerDon(
    state: GameState,
    owner: PlayerId,
    toArea: AreaRef,
    position: CardPosition = CardPosition.BOTTOM,
    costAreaState: CardState = CardState.ACTIVE,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): StateMutationResult {
    val invBefore = GameStateInvariant.check(state)
    if (invBefore.isNotEmpty()) return StateMutationResult.Invalid(invBefore)

    if (toArea.area !in DON_AREAS) {
      return StateMutationResult.Impossible("DON can only be registered in DON_DECK or COST_AREA")
    }
    val newId = DonInstanceId(state.nextDonId)
    val newDon = DonInstance(
      id = newId,
      owner = owner,
      state = if (toArea.area == GameArea.COST_AREA) costAreaState else null,
    )
    var newState = state.copy(
      dons = state.dons + (newId to newDon),
      nextDonId = state.nextDonId + 1,
    )
    newState = addDonToArea(newState, toArea, newId, position)

    val invAfter = GameStateInvariant.check(newState)
    if (invAfter.isNotEmpty()) return StateMutationResult.Invalid(invAfter)
    return StateMutationResult.Success(newState, emptyList())
  }

  private fun eventCtx(template: GameEventContext, seq: GameEventSequence): GameEventContext {
    val id = seq.allocate()
    return template.copy(eventId = id.eventId, sequence = id.sequence)
  }

  private fun findCardLocation(state: GameState, cardId: CardInstanceId): CardLocation? {
    for ((pid, ps) in state.players) {
      var found: CardLocation? = null
      forEachArea(ps) { area, areaState ->
        if (found == null && cardId in areaState.cards) found = CardLocation(pid, area)
      }
      if (found != null) return found
    }
    return null
  }

  private fun findDonLocation(state: GameState, donId: DonInstanceId): DonLocation? {
    for ((pid, ps) in state.players) {
      var found: DonLocation? = null
      forEachArea(ps) { area, areaState ->
        if (found == null && donId in areaState.dons) found = DonLocation.Area(pid, area)
      }
      if (found != null) return found
    }
    for ((cid, card) in state.cards) {
      if (donId in card.attachedDon) return DonLocation.Attached(cid)
    }
    return null
  }

  private fun removeCardFromArea(state: GameState, loc: CardLocation, cardId: CardInstanceId): GameState {
    val player = state.players[loc.player] ?: return state
    val areaState = getArea(player, loc.area)
    val newArea = areaState.copy(cards = areaState.cards - cardId)
    val newPlayer = setArea(player, loc.area, newArea)
    return state.copy(players = state.players + (loc.player to newPlayer))
  }

  private fun addCardToArea(
    state: GameState, toArea: AreaRef, cardId: CardInstanceId, position: CardPosition,
  ): GameState {
    val player = state.players[toArea.player] ?: return state
    val areaState = getArea(player, toArea.area)
    val newList = when (position) {
      CardPosition.TOP -> listOf(cardId) + areaState.cards
      CardPosition.BOTTOM, CardPosition.NORMAL -> areaState.cards + cardId
    }
    val newArea = areaState.copy(cards = newList)
    val newPlayer = setArea(player, toArea.area, newArea)
    return state.copy(players = state.players + (toArea.player to newPlayer))
  }

  private fun removeDonFromArea(state: GameState, loc: DonLocation.Area, donId: DonInstanceId): GameState {
    val player = state.players[loc.player] ?: return state
    val areaState = getArea(player, loc.area)
    val newArea = areaState.copy(dons = areaState.dons - donId)
    val newPlayer = setArea(player, loc.area, newArea)
    return state.copy(players = state.players + (loc.player to newPlayer))
  }

  private fun addDonToArea(
    state: GameState, toArea: AreaRef, donId: DonInstanceId, position: CardPosition,
  ): GameState {
    val player = state.players[toArea.player] ?: return state
    val areaState = getArea(player, toArea.area)
    val newList = when (position) {
      CardPosition.TOP -> listOf(donId) + areaState.dons
      CardPosition.BOTTOM, CardPosition.NORMAL -> areaState.dons + donId
    }
    val newArea = areaState.copy(dons = newList)
    val newPlayer = setArea(player, toArea.area, newArea)
    return state.copy(players = state.players + (toArea.player to newPlayer))
  }

  private fun returnDonToCostAreaRested(
    state: GameState, donId: DonInstanceId, owner: PlayerId,
  ): GameState {
    val don = state.dons[donId] ?: return state
    var newState = state
    for ((pid, ps) in newState.players) {
      forEachArea(ps) { area, areaState ->
        if (donId in areaState.dons) {
          newState = removeDonFromArea(newState, DonLocation.Area(pid, area), donId)
        }
      }
    }
    for ((cid, card) in newState.cards) {
      if (donId in card.attachedDon) {
        newState = newState.copy(
          cards = newState.cards + (cid to card.copy(attachedDon = card.attachedDon - donId)),
        )
      }
    }
    newState = newState.copy(dons = newState.dons + (donId to don.copy(state = CardState.RESTED)))
    newState = addDonToArea(newState, AreaRef(owner, GameArea.COST_AREA), donId, CardPosition.NORMAL)
    return newState
  }

  private fun faceForArea(area: GameArea): CardFace = when (area) {
    GameArea.DECK, GameArea.LIFE_AREA -> CardFace.FACE_DOWN
    else -> CardFace.FACE_UP
  }
}