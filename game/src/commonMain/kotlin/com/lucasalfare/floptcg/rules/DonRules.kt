package com.lucasalfare.floptcg.rules

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardPosition
import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.state.AreaRef
import com.lucasalfare.floptcg.state.GameState
import com.lucasalfare.floptcg.state.GameStateInvariant
import com.lucasalfare.floptcg.state.GameStateMutator
import com.lucasalfare.floptcg.state.StateMutationResult

class DonRules {
  fun addDon(
    state: GameState,
    player: PlayerId,
    quantity: Int,
    arrivalState: CardState,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): DonOperationResult {
    validateState(state)?.let { return failure(state, it) }
    if (quantity < 0) return failure(state, "ADD_DON quantity cannot be negative")
    val playerState = state.players[player]
      ?: return failure(state, "Player $player does not exist")

    val selected = playerState.donDeck.dons.take(quantity)
    if (selected.any { state.dons[it]?.owner != player }) {
      return failure(state, "ADD_DON found a DON!! that is not owned by $player")
    }

    var currentState = state
    val events = mutableListOf<GameEvent>()

    for (donId in selected) {
      when (
        val mutation = GameStateMutator.moveDon(
          state = currentState,
          donId = donId,
          toArea = AreaRef(player, GameArea.COST_AREA),
          position = CardPosition.BOTTOM,
          costAreaState = arrivalState,
          baseContext = baseContext,
          sequence = sequence,
        )
      ) {
        is StateMutationResult.Success -> {
          currentState = mutation.newState
          events += mutation.events
        }
        is StateMutationResult.Impossible -> return failure(state, mutation.reason)
        is StateMutationResult.Invalid -> return failure(
          state,
          mutation.violations.joinToString { "${it.code}: ${it.message}" },
        )
      }
    }

    return success(currentState, selected.size, events)
  }

  fun giveDon(
    state: GameState,
    recipient: CardInstanceId,
    quantity: Int,
    sourceState: CardState,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    restedSourceAuthorized: Boolean = false,
  ): DonOperationResult {
    validateState(state)?.let { return failure(state, it) }
    if (quantity < 0) return failure(state, "GIVE_DON quantity cannot be negative")
    if (sourceState == CardState.RESTED && !restedSourceAuthorized) {
      return failure(state, "GIVE_DON cannot use RESTED DON!! without explicit text/FAQ authorization")
    }

    val host = state.cards[recipient]
      ?: return failure(state, "GIVE_DON recipient $recipient does not exist")
    val hostArea = findCardArea(state, recipient)
      ?: return failure(state, "GIVE_DON recipient $recipient is not in the Field")
    if (hostArea.area !in setOf(GameArea.LEADER_AREA, GameArea.CHARACTER_AREA)) {
      return failure(state, "GIVE_DON recipient must be a Leader or Character in the Field")
    }
    if (host.controller != hostArea.player) {
      return failure(state, "GIVE_DON recipient $recipient is not controlled by its Field player")
    }

    val player = host.controller
    val playerState = state.players[player]
      ?: return failure(state, "Recipient controller $player does not exist")
    val selected = playerState.costArea.dons
      .filter { state.dons[it]?.state == sourceState }
      .take(quantity)

    var currentState = state
    val events = mutableListOf<GameEvent>()

    for (donId in selected) {
      when (
        val mutation = GameStateMutator.attachDon(
          state = currentState,
          donId = donId,
          hostCardId = recipient,
          baseContext = baseContext,
          sequence = sequence,
          sourceState = sourceState,
          allowRestedSource = restedSourceAuthorized,
        )
      ) {
        is StateMutationResult.Success -> {
          currentState = mutation.newState
          events += mutation.events
        }
        is StateMutationResult.Impossible -> return failure(state, mutation.reason)
        is StateMutationResult.Invalid -> return failure(
          state,
          mutation.violations.joinToString { "${it.code}: ${it.message}" },
        )
      }
    }

    return success(currentState, selected.size, events)
  }

  fun donMinus(
    state: GameState,
    player: PlayerId,
    quantity: Int,
    selectedDonIds: List<DonInstanceId>,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): DonOperationResult {
    validateState(state)?.let { return failure(state, it) }
    if (quantity < 0) return failure(state, "DON_MINUS quantity cannot be negative")
    if (player !in state.players) return failure(state, "Player $player does not exist")
    if (selectedDonIds.distinct().size != selectedDonIds.size) {
      return failure(state, "DON_MINUS selection contains duplicate DON!! instances")
    }
    if (selectedDonIds.size > quantity) {
      return failure(state, "DON_MINUS selected ${selectedDonIds.size} DON!! but requested only $quantity")
    }

    val eligible = eligibleDonMinus(state, player)
    val eligibleSet = eligible.toSet()
    if (selectedDonIds.any { it !in eligibleSet }) {
      return failure(
        state,
        "DON_MINUS can select only this player's DON!! in Leader Area, Character Area, or Cost Area",
      )
    }
    if (eligible.size >= quantity && selectedDonIds.size != quantity) {
      return failure(state, "DON_MINUS requires exactly $quantity selected DON!!")
    }
    if (eligible.size < quantity && selectedDonIds.toSet() != eligibleSet) {
      return failure(state, "DON_MINUS can move only as many DON!! as are available")
    }

    var currentState = state
    val events = mutableListOf<GameEvent>()

    for (donId in selectedDonIds) {
      when (
        val mutation = GameStateMutator.moveDonToDeck(
          state = currentState,
          donId = donId,
          player = player,
          baseContext = baseContext,
          sequence = sequence,
        )
      ) {
        is StateMutationResult.Success -> {
          currentState = mutation.newState
          events += mutation.events
        }
        is StateMutationResult.Impossible -> return failure(state, mutation.reason)
        is StateMutationResult.Invalid -> return failure(
          state,
          mutation.violations.joinToString { "${it.code}: ${it.message}" },
        )
      }
    }

    return success(currentState, selectedDonIds.size, events)
  }

  fun setCostAreaDonState(
    state: GameState,
    player: PlayerId,
    donIds: List<DonInstanceId>,
    newState: CardState,
  ): DonOperationResult {
    validateState(state)?.let { return failure(state, it) }
    val playerState = state.players[player]
      ?: return failure(state, "Player $player does not exist")
    if (donIds.distinct().size != donIds.size) {
      return failure(state, "DON state selection contains duplicate instances")
    }
    if (donIds.any { it !in playerState.costArea.dons }) {
      return failure(state, "Only DON!! in player $player's Cost Area can change state")
    }

    var currentState = state
    for (donId in donIds) {
      when (val mutation = GameStateMutator.setDonState(currentState, donId, newState)) {
        is StateMutationResult.Success -> currentState = mutation.newState
        is StateMutationResult.Impossible -> return failure(state, mutation.reason)
        is StateMutationResult.Invalid -> return failure(
          state,
          mutation.violations.joinToString { "${it.code}: ${it.message}" },
        )
      }
    }

    return success(currentState, 0, emptyList())
  }

  fun refreshDon(
    state: GameState,
    player: PlayerId,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
  ): DonOperationResult {
    validateState(state)?.let { return failure(state, it) }
    val playerState = state.players[player]
      ?: return failure(state, "Player $player does not exist")
    val attachedCount = (playerState.leaderArea.cards + playerState.characterArea.cards)
      .sumOf { state.cards[it]?.attachedDon?.size ?: 0 }

    val returned = when (
      val mutation = GameStateMutator.returnAttachedDons(
        state = state,
        player = player,
        baseContext = baseContext,
        sequence = sequence,
      )
    ) {
      is StateMutationResult.Success -> mutation
      is StateMutationResult.Impossible -> return failure(state, mutation.reason)
      is StateMutationResult.Invalid -> return failure(
        state,
        mutation.violations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    val costDonIds = returned.newState.players.getValue(player).costArea.dons
    val activated = setCostAreaDonState(
      state = returned.newState,
      player = player,
      donIds = costDonIds,
      newState = CardState.ACTIVE,
    )
    if (activated is DonOperationResult.Failure) return failure(state, activated.reason)

    return success(activated.state, attachedCount, returned.events)
  }

  fun eligibleDonMinus(
    state: GameState,
    player: PlayerId,
  ): List<DonInstanceId> {
    val playerState = state.players[player] ?: return emptyList()
    val attached = (playerState.leaderArea.cards + playerState.characterArea.cards).flatMap { cardId ->
      state.cards[cardId]?.attachedDon.orEmpty()
    }
    return (attached + playerState.costArea.dons)
      .filter { state.dons[it]?.owner == player }
      .distinct()
  }

  fun countDonGivenToSource(state: GameState, source: CardInstanceId): Int? =
    state.cards[source]?.attachedDon?.size

  fun countDonInField(state: GameState, player: PlayerId): Int? =
    state.players[player]?.costArea?.dons?.count { state.dons[it]?.owner == player }

  fun countDonInCostArea(state: GameState, player: PlayerId): Int? =
    state.players[player]?.costArea?.dons?.count { state.dons[it]?.owner == player }

  fun countDonInDeck(state: GameState, player: PlayerId): Int? =
    state.players[player]?.donDeck?.dons?.count { state.dons[it]?.owner == player }

  private fun findCardArea(state: GameState, cardId: CardInstanceId): AreaRef? {
    for ((playerId, player) in state.players) {
      if (cardId in player.leaderArea.cards) return AreaRef(playerId, GameArea.LEADER_AREA)
      if (cardId in player.characterArea.cards) return AreaRef(playerId, GameArea.CHARACTER_AREA)
      if (cardId in player.stageArea.cards) return AreaRef(playerId, GameArea.STAGE_AREA)
    }
    return null
  }

  private fun validateState(state: GameState): String? {
    val violations = GameStateInvariant.check(state)
    return violations.takeIf { it.isNotEmpty() }
      ?.joinToString { "${it.code}: ${it.message}" }
  }

  private fun success(
    state: GameState,
    movedQuantity: Int,
    events: List<GameEvent>,
  ) = DonOperationResult.Success(state, movedQuantity, events)

  private fun failure(state: GameState, reason: String) = DonOperationResult.Failure(state, reason)
}
