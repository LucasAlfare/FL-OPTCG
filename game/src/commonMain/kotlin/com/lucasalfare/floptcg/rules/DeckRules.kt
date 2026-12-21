
package com.lucasalfare.floptcg.rules

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardPosition
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.effect.EffectContext
import com.lucasalfare.floptcg.effect.SelectionResult
import com.lucasalfare.floptcg.event.CardDrawn
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.state.AreaRef
import com.lucasalfare.floptcg.state.GameState
import com.lucasalfare.floptcg.state.GameStateInvariant
import com.lucasalfare.floptcg.state.GameStateMutator
import com.lucasalfare.floptcg.state.StateMutationResult
import kotlin.random.Random

data class DrawOutcome(
  val requestedQuantity: Int,
  val drawnCards: List<CardInstanceId>,
  val deckEmptyAfterDraw: Boolean,
)

data class ShuffleOutcome(
  val shuffledCardCount: Int,
)

class DeckRules(
  private val movementRules: CardMovementRules = CardMovementRules(),
  private val zoneRules: ZoneRules = ZoneRules(),
) {
  /**
   * Draws from the top of the player's Deck, one card at a time.
   *
   * An empty Deck stops the procedure. Rule Processing is deliberately left
   * to the caller's later checkpoint.
   */
  fun draw(
    state: GameState,
    player: PlayerId,
    quantity: Int,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<DrawOutcome> {
    if (quantity < 0) {
      return ZoneRuleResult.Failure(state, "DRAW quantity cannot be negative")
    }

    if (player !in state.players) {
      return ZoneRuleResult.Failure(state, "Player $player does not exist")
    }

    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    var currentState = state
    var currentEffectContext = effectContext
    val drawnCards = mutableListOf<CardInstanceId>()
    val events = mutableListOf<GameEvent>()

    while (drawnCards.size < quantity) {
      val topCard = currentState.players[player]?.deck?.cards?.firstOrNull() ?: break

      when (
        val movement = movementRules.moveCard(
          state = currentState,
          cardId = topCard,
          destination = AreaRef(player, GameArea.HAND),
          baseContext = baseContext,
          sequence = sequence,
          sourceArea = AreaRef(player, GameArea.DECK),
          position = CardPosition.BOTTOM,
          effectContext = currentEffectContext,
        )
      ) {
        is ZoneRuleResult.Failure -> {
          return ZoneRuleResult.Failure(state, movement.reason)
        }

        is ZoneRuleResult.Success -> {
          currentState = movement.state
          currentEffectContext = movement.effectContext
          events += movement.events

          val drawnCard = movement.value.currentId
          drawnCards += drawnCard

          val identity = sequence.allocate()
          events += CardDrawn(
            context = baseContext.copy(
              eventId = identity.eventId,
              sequence = identity.sequence,
            ),
            player = player,
            card = drawnCard,
          )
        }
      }
    }

    val deckEmpty = currentState.players[player]?.deck?.cards?.isEmpty() ?: true

    return ZoneRuleResult.Success(
      state = currentState,
      value = DrawOutcome(
        requestedQuantity = quantity,
        drawnCards = drawnCards,
        deckEmptyAfterDraw = deckEmpty,
      ),
      events = events,
      effectContext = currentEffectContext,
    )
  }

  /**
   * Moves selected cards from a player's Hand to each card owner's Trash.
   *
   * Multiple cards entering the same Trash are inserted together in the
   * supplied order, at the top of that Trash.
   */
  fun trashFromHand(
    state: GameState,
    player: PlayerId,
    cardIds: List<CardInstanceId>,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    selection: SelectionResult? = null,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<List<CardMovement>> {
    val source = AreaRef(player, GameArea.HAND)

    if (player !in state.players) {
      return ZoneRuleResult.Failure(state, "Player $player does not exist")
    }

    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    if (cardIds.distinct().size != cardIds.size) {
      return ZoneRuleResult.Failure(state, "TRASH_HAND contains duplicate cards")
    }

    if (selection != null) {
      zoneRules.validateSelectionOrder(selection, cardIds)?.let {
        return ZoneRuleResult.Failure(state, it)
      }

      if (selection.areas.isNotEmpty() &&
        selection.areas.none { it.player == player && it.area == GameArea.HAND }
      ) {
        return ZoneRuleResult.Failure(
          state,
          "TRASH_HAND selection does not originate from the player's Hand",
        )
      }
    }

    val cardsByOwner = linkedMapOf<PlayerId, MutableList<CardInstanceId>>()

    for (cardId in cardIds) {
      if (zoneRules.findCardLocation(state, cardId) != source) {
        return ZoneRuleResult.Failure(
          state,
          "Card $cardId is not in HAND of player $player",
        )
      }

      val owner = state.cards[cardId]?.owner
        ?: return ZoneRuleResult.Failure(state, "Card $cardId does not exist")

      if (owner !in state.players) {
        return ZoneRuleResult.Failure(
          state,
          "Owner $owner of card $cardId does not exist",
        )
      }

      cardsByOwner.getOrPut(owner) { mutableListOf() } += cardId
    }

    var currentState = state
    var currentEffectContext = effectContext
    val movements = mutableListOf<CardMovement>()
    val events = mutableListOf<GameEvent>()

    for ((owner, ownerCards) in cardsByOwner) {
      val ownerSelection = selection?.copy(cards = ownerCards)

      when (
        val result = movementRules.moveCards(
          state = currentState,
          cardIds = ownerCards,
          destination = AreaRef(owner, GameArea.TRASH),
          baseContext = baseContext,
          sequence = sequence,
          sourceArea = source,
          position = CardPosition.TOP,
          selection = ownerSelection,
          effectContext = currentEffectContext,
        )
      ) {
        is ZoneRuleResult.Failure -> {
          return ZoneRuleResult.Failure(state, result.reason)
        }

        is ZoneRuleResult.Success -> {
          currentState = result.state
          currentEffectContext = result.effectContext
          movements += result.value
          events += result.events
        }
      }
    }

    return ZoneRuleResult.Success(
      state = currentState,
      value = movements,
      events = events,
      effectContext = currentEffectContext,
    )
  }

  /**
   * Trashes cards selected from a player's Deck.
   *
   * The selection must already have been resolved by SelectionResolver.
   * Cards are moved individually, in selection order, to the top of their
   * respective owners' Trash.
   */
  fun trashFromDeck(
    state: GameState,
    player: PlayerId,
    selection: SelectionResult,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<List<CardMovement>> {
    val source = AreaRef(player, GameArea.DECK)
    val cardIds = selection.cards

    if (player !in state.players) {
      return ZoneRuleResult.Failure(state, "Player $player does not exist")
    }

    if (selection.objectKind != com.lucasalfare.floptcg.fcl.model.CardObjectKind.CARD ||
      selection.dons.isNotEmpty()
    ) {
      return ZoneRuleResult.Failure(state, "TRASH_DECK requires a CARD selection")
    }

    if (selection.areas.none { it.player == player && it.area == GameArea.DECK }) {
      return ZoneRuleResult.Failure(
        state,
        "TRASH_DECK selection does not originate from the player's Deck",
      )
    }

    zoneRules.validateSelectionOrder(selection, cardIds)?.let {
      return ZoneRuleResult.Failure(state, it)
    }

    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    for (cardId in cardIds) {
      if (zoneRules.findCardLocation(state, cardId) != source) {
        return ZoneRuleResult.Failure(
          state,
          "Selected card $cardId is no longer in DECK of player $player",
        )
      }

      val owner = state.cards[cardId]?.owner
        ?: return ZoneRuleResult.Failure(state, "Card $cardId does not exist")

      if (owner !in state.players) {
        return ZoneRuleResult.Failure(
          state,
          "Owner $owner of card $cardId does not exist",
        )
      }
    }

    var currentState = state
    var currentEffectContext = effectContext
    val movements = mutableListOf<CardMovement>()
    val events = mutableListOf<GameEvent>()

    for (cardId in cardIds) {
      val owner = currentState.cards[cardId]?.owner
        ?: return ZoneRuleResult.Failure(state, "Card $cardId disappeared during TRASH_DECK")

      when (
        val result = movementRules.moveCard(
          state = currentState,
          cardId = cardId,
          destination = AreaRef(owner, GameArea.TRASH),
          baseContext = baseContext,
          sequence = sequence,
          sourceArea = source,
          position = CardPosition.TOP,
          effectContext = currentEffectContext,
        )
      ) {
        is ZoneRuleResult.Failure -> {
          return ZoneRuleResult.Failure(state, result.reason)
        }

        is ZoneRuleResult.Success -> {
          currentState = result.state
          currentEffectContext = result.effectContext
          movements += result.value
          events += result.events
        }
      }
    }

    return ZoneRuleResult.Success(
      state = currentState,
      value = movements,
      events = events,
      effectContext = currentEffectContext,
    )
  }

  /**
   * Trashes the top N cards of a Deck without exposing them as a selection.
   * The Deck is read only to obtain its current top card for each move.
   */
  fun trashTopDeck(
    state: GameState,
    player: PlayerId,
    quantity: Int,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<List<CardMovement>> {
    if (quantity < 0) {
      return ZoneRuleResult.Failure(state, "TRASH_DECK quantity cannot be negative")
    }

    if (player !in state.players) {
      return ZoneRuleResult.Failure(state, "Player $player does not exist")
    }

    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    val source = AreaRef(player, GameArea.DECK)
    var currentState = state
    var currentEffectContext = effectContext
    val movements = mutableListOf<CardMovement>()
    val events = mutableListOf<GameEvent>()

    while (movements.size < quantity) {
      val topCard = currentState.players[player]?.deck?.cards?.firstOrNull() ?: break

      val owner = currentState.cards[topCard]?.owner
        ?: return ZoneRuleResult.Failure(state, "Top card $topCard does not exist")

      if (owner !in currentState.players) {
        return ZoneRuleResult.Failure(
          state,
          "Owner $owner of top card $topCard does not exist",
        )
      }

      when (
        val result = movementRules.moveCard(
          state = currentState,
          cardId = topCard,
          destination = AreaRef(owner, GameArea.TRASH),
          baseContext = baseContext,
          sequence = sequence,
          sourceArea = source,
          position = CardPosition.TOP,
          effectContext = currentEffectContext,
        )
      ) {
        is ZoneRuleResult.Failure -> {
          return ZoneRuleResult.Failure(state, result.reason)
        }

        is ZoneRuleResult.Success -> {
          currentState = result.state
          currentEffectContext = result.effectContext
          movements += result.value
          events += result.events
        }
      }
    }

    return ZoneRuleResult.Success(
      state = currentState,
      value = movements,
      events = events,
      effectContext = currentEffectContext,
    )
  }

  fun shuffleDeck(
    state: GameState,
    player: PlayerId,
    random: Random,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<ShuffleOutcome> {
    val playerState = state.players[player]
      ?: return ZoneRuleResult.Failure(state, "Player $player does not exist")

    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    val currentOrder = playerState.deck.cards
    val shuffledOrder = currentOrder.shuffled(random)

    return when (
      val mutation = GameStateMutator.reorderArea(
        state = state,
        areaRef = AreaRef(player, GameArea.DECK),
        newOrder = shuffledOrder,
        baseContext = baseContext,
        sequence = sequence,
      )
    ) {
      is StateMutationResult.Success -> ZoneRuleResult.Success(
        state = mutation.newState,
        value = ShuffleOutcome(currentOrder.size),
        events = mutation.events,
        effectContext = effectContext?.copy(gameState = mutation.newState),
      )

      is StateMutationResult.Impossible -> ZoneRuleResult.Failure(
        state,
        mutation.reason,
      )

      is StateMutationResult.Invalid -> ZoneRuleResult.Failure(
        state,
        mutation.violations.joinToString { "${it.code}: ${it.message}" },
      )
    }
  }
}
