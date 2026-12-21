
package com.lucasalfare.floptcg.rules

import com.lucasalfare.floptcg.card.CardCatalog
import com.lucasalfare.floptcg.core.CardFace
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardPosition
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.effect.EffectContext
import com.lucasalfare.floptcg.effect.SelectionResolver
import com.lucasalfare.floptcg.effect.SelectionResult
import com.lucasalfare.floptcg.event.CardMoved
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.state.AreaRef
import com.lucasalfare.floptcg.state.GameState
import com.lucasalfare.floptcg.state.GameStateInvariant
import com.lucasalfare.floptcg.state.GameStateMutator
import com.lucasalfare.floptcg.state.StateMutationResult

data class CardMovement(
  val previousId: CardInstanceId,
  val currentId: CardInstanceId,
  val source: AreaRef,
  val destination: AreaRef,
)

class CardMovementRules(
  private val zoneRules: ZoneRules = ZoneRules(),
  private val selectionResolver: SelectionResolver = SelectionResolver(),
) {
  fun moveCard(
    state: GameState,
    cardId: CardInstanceId,
    destination: AreaRef,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    sourceArea: AreaRef? = null,
    position: CardPosition = CardPosition.NORMAL,
    face: CardFace? = null,
    effectContext: EffectContext? = null,
    cardCatalog: CardCatalog? = effectContext?.cardCatalog,
  ): ZoneRuleResult<CardMovement> {
    return when (
      val result = moveCards(
        state = state,
        cardIds = listOf(cardId),
        destination = destination,
        baseContext = baseContext,
        sequence = sequence,
        sourceArea = sourceArea,
        position = position,
        face = face,
        effectContext = effectContext,
        cardCatalog = cardCatalog,
      )
    ) {
      is ZoneRuleResult.Failure -> result
      is ZoneRuleResult.Success -> {
        val movement = result.value.singleOrNull()
          ?: return ZoneRuleResult.Failure(state, "Single-card movement produced no movement result")

        ZoneRuleResult.Success(
          state = result.state,
          value = movement,
          events = result.events,
          effectContext = result.effectContext,
        )
      }
    }
  }

  /**
   * Moves a previously resolved list of cards.
   *
   * For TOP insertion, the mutator is called in reverse input order so the
   * resulting area preserves the supplied top-to-bottom order.
   */
  fun moveCards(
    state: GameState,
    cardIds: List<CardInstanceId>,
    destination: AreaRef,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    sourceArea: AreaRef? = null,
    position: CardPosition = CardPosition.NORMAL,
    face: CardFace? = null,
    selection: SelectionResult? = null,
    effectContext: EffectContext? = null,
    cardCatalog: CardCatalog? = effectContext?.cardCatalog,
  ): ZoneRuleResult<List<CardMovement>> {
    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    if (cardIds.distinct().size != cardIds.size) {
      return ZoneRuleResult.Failure(state, "A movement cannot contain duplicate card instances")
    }

    if (cardIds.isEmpty()) {
      return ZoneRuleResult.Success(
        state = state,
        value = emptyList(),
        effectContext = effectContext,
      )
    }

    if (selection != null) {
      zoneRules.validateSelectionOrder(selection, cardIds)?.let {
        return ZoneRuleResult.Failure(state, it)
      }
    }

    zoneRules.validateCardDestination(
      state = state,
      destination = destination,
      movingCards = cardIds,
      cardCatalog = cardCatalog ?: effectContext?.cardCatalog,
    )?.let {
      return ZoneRuleResult.Failure(state, it)
    }

    zoneRules.validateFace(destination, face)?.let {
      return ZoneRuleResult.Failure(state, it)
    }

    for (cardId in cardIds) {
      if (cardId !in state.cards) {
        return ZoneRuleResult.Failure(state, "Card $cardId does not exist")
      }

      val actualSource = zoneRules.findCardLocation(state, cardId)
        ?: return ZoneRuleResult.Failure(
          state,
          "Card $cardId is not present in any card area",
        )

      if (sourceArea != null && actualSource != sourceArea) {
        return ZoneRuleResult.Failure(
          state,
          "Card $cardId is in ${actualSource.area} of ${actualSource.player}, not ${sourceArea.area} of ${sourceArea.player}",
        )
      }

      if (actualSource == destination) {
        return ZoneRuleResult.Failure(
          state,
          "Moving within the same area must use POSITION_CARD",
        )
      }
    }

    var currentState = state
    var currentEffectContext = effectContext
    val events = mutableListOf<GameEvent>()
    val movementsByOriginalId = mutableMapOf<CardInstanceId, CardMovement>()

    val processingOrder = if (position == CardPosition.TOP) {
      cardIds.asReversed()
    } else {
      cardIds
    }

    for (cardId in processingOrder) {
      val actualSource = zoneRules.findCardLocation(currentState, cardId)
        ?: return ZoneRuleResult.Failure(
          state,
          "Card $cardId disappeared during movement",
        )

      when (
        val mutation = GameStateMutator.moveCard(
          state = currentState,
          cardId = cardId,
          toArea = destination,
          position = position,
          baseContext = baseContext,
          sequence = sequence,
        )
      ) {
        is StateMutationResult.Impossible -> {
          return ZoneRuleResult.Failure(state, mutation.reason)
        }

        is StateMutationResult.Invalid -> {
          return ZoneRuleResult.Failure(
            state,
            mutation.violations.joinToString { "${it.code}: ${it.message}" },
          )
        }

        is StateMutationResult.Success -> {
          val movementEvent = mutation.events
            .filterIsInstance<CardMoved>()
            .lastOrNull()
            ?: return ZoneRuleResult.Failure(
              state,
              "GameStateMutator.moveCard did not emit CardMoved for $cardId",
            )

          var movedState = mutation.newState

          if (face != null) {
            when (
              val faceMutation = GameStateMutator.setFace(
                state = movedState,
                cardId = movementEvent.card,
                newFace = face,
                baseContext = baseContext,
                sequence = sequence,
              )
            ) {
              is StateMutationResult.Success -> movedState = faceMutation.newState

              is StateMutationResult.Impossible -> {
                return ZoneRuleResult.Failure(state, faceMutation.reason)
              }

              is StateMutationResult.Invalid -> {
                return ZoneRuleResult.Failure(
                  state,
                  faceMutation.violations.joinToString { "${it.code}: ${it.message}" },
                )
              }
            }
          }

          currentState = movedState
          events += mutation.events

          movementsByOriginalId[cardId] = CardMovement(
            previousId = cardId,
            currentId = movementEvent.card,
            source = actualSource,
            destination = destination,
          )

          currentEffectContext = currentEffectContext?.let {
            selectionResolver.recordMovement(
              it.copy(gameState = currentState),
              cardId,
            )
          }
        }
      }
    }

    return ZoneRuleResult.Success(
      state = currentState,
      value = cardIds.map { movementsByOriginalId.getValue(it) },
      events = events,
      effectContext = currentEffectContext,
    )
  }

  fun returnCard(
    state: GameState,
    cardId: CardInstanceId,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    sourceArea: AreaRef? = null,
    effectContext: EffectContext? = null,
    cardCatalog: CardCatalog? = effectContext?.cardCatalog,
  ): ZoneRuleResult<CardMovement> {
    val card = state.cards[cardId]
      ?: return ZoneRuleResult.Failure(state, "Card $cardId does not exist")

    val ownerHand = AreaRef(card.owner, GameArea.HAND)

    return moveCard(
      state = state,
      cardId = cardId,
      destination = ownerHand,
      baseContext = baseContext,
      sequence = sequence,
      sourceArea = sourceArea,
      position = CardPosition.BOTTOM,
      effectContext = effectContext,
      cardCatalog = cardCatalog,
    )
  }
}
