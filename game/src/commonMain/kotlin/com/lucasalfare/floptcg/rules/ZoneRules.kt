
package com.lucasalfare.floptcg.rules

import com.lucasalfare.floptcg.card.CardCatalog
import com.lucasalfare.floptcg.core.CardCategory
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardPosition
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.effect.EffectContext
import com.lucasalfare.floptcg.effect.EvaluationResult
import com.lucasalfare.floptcg.effect.LookResult
import com.lucasalfare.floptcg.effect.ResolvedReference
import com.lucasalfare.floptcg.effect.RevealResult
import com.lucasalfare.floptcg.effect.SelectionResolver
import com.lucasalfare.floptcg.effect.SelectionResult
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.fcl.model.CardObjectKind
import com.lucasalfare.floptcg.fcl.model.OperationKind
import com.lucasalfare.floptcg.fcl.model.ResolutionStep
import com.lucasalfare.floptcg.state.AreaRef
import com.lucasalfare.floptcg.state.GameState
import com.lucasalfare.floptcg.state.GameStateInvariant
import com.lucasalfare.floptcg.state.GameStateMutator
import com.lucasalfare.floptcg.state.PlayerState
import com.lucasalfare.floptcg.state.StateMutationResult

sealed interface ZoneRuleResult<out T> {
  data class Success<T>(
    val state: GameState,
    val value: T,
    val events: List<GameEvent> = emptyList(),
    val effectContext: EffectContext? = null,
  ) : ZoneRuleResult<T>

  data class Failure(
    val state: GameState,
    val reason: String,
  ) : ZoneRuleResult<Nothing>
}

class ZoneRules(
  private val selectionResolver: SelectionResolver = SelectionResolver(),
) {
  fun look(
    step: ResolutionStep,
    context: EffectContext,
  ): ZoneRuleResult<LookResult> {
    if (step.operation != OperationKind.LOOK) {
      return ZoneRuleResult.Failure(
        context.gameState,
        "LOOK requires operation LOOK",
      )
    }

    return when (val result = selectionResolver.resolveLook(step, context)) {
      is EvaluationResult.Success -> {
        val nextContext = selectionResolver.registerLook(context, result.value)
        ZoneRuleResult.Success(
          state = context.gameState,
          value = result.value,
          effectContext = nextContext,
        )
      }

      is EvaluationResult.Failure -> ZoneRuleResult.Failure(
        context.gameState,
        "${result.error.code}: ${result.error.message}",
      )
    }
  }

  fun reveal(
    step: ResolutionStep,
    context: EffectContext,
  ): ZoneRuleResult<RevealResult> {
    if (step.operation != OperationKind.REVEAL) {
      return ZoneRuleResult.Failure(
        context.gameState,
        "REVEAL requires operation REVEAL",
      )
    }

    return when (val result = selectionResolver.resolveReveal(step, context)) {
      is EvaluationResult.Success -> {
        val nextContext = selectionResolver.registerReveal(
          context,
          step.id,
          result.value,
        )
        ZoneRuleResult.Success(
          state = context.gameState,
          value = result.value,
          effectContext = nextContext,
        )
      }

      is EvaluationResult.Failure -> ZoneRuleResult.Failure(
        context.gameState,
        "${result.error.code}: ${result.error.message}",
      )
    }
  }

  /**
   * Reorders selected cards already present in one area.
   *
   * The SelectionResolver must have completed any authorized order_chooser
   * decision before this method is called.
   */
  fun positionCards(
    state: GameState,
    area: AreaRef,
    selection: SelectionResult,
    position: CardPosition,
    baseContext: GameEventContext,
    sequence: GameEventSequence,
    effectContext: EffectContext? = null,
  ): ZoneRuleResult<List<CardInstanceId>> {
    val invariantViolations = GameStateInvariant.check(state)
    if (invariantViolations.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        invariantViolations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    if (area.area !in CARD_AREAS) {
      return ZoneRuleResult.Failure(
        state,
        "POSITION_CARD cannot reorder ${area.area}",
      )
    }

    val player = state.players[area.player]
      ?: return ZoneRuleResult.Failure(state, "Player ${area.player} does not exist")

    val currentArea = areaState(player, area.area)

    if (selection.objectKind != CardObjectKind.CARD || selection.dons.isNotEmpty()) {
      return ZoneRuleResult.Failure(
        state,
        "POSITION_CARD requires a CARD selection",
      )
    }

    if (selection.areas.isNotEmpty() &&
      selection.areas.none { it.player == area.player && it.area == area.area }
    ) {
      return ZoneRuleResult.Failure(
        state,
        "The selection does not originate from ${area.area} of player ${area.player}",
      )
    }

    val selectedCards = selection.cards

    if (selectedCards.distinct().size != selectedCards.size) {
      return ZoneRuleResult.Failure(state, "POSITION_CARD contains duplicate cards")
    }

    if (selectedCards.any { it !in currentArea.cards }) {
      return ZoneRuleResult.Failure(
        state,
        "Every positioned card must currently belong to the target area",
      )
    }

    validateSelectionOrder(selection, selectedCards)?.let {
      return ZoneRuleResult.Failure(state, it)
    }

    if (selectedCards.isEmpty() || position == CardPosition.NORMAL) {
      return ZoneRuleResult.Success(
        state = state,
        value = currentArea.cards,
        effectContext = effectContext,
      )
    }

    val selectedSet = selectedCards.toSet()
    val remaining = currentArea.cards.filterNot { it in selectedSet }

    val newOrder = when (position) {
      CardPosition.TOP -> selectedCards + remaining
      CardPosition.BOTTOM -> remaining + selectedCards
      CardPosition.NORMAL -> currentArea.cards
    }

    return when (
      val mutation = GameStateMutator.reorderArea(
        state = state,
        areaRef = area,
        newOrder = newOrder,
        baseContext = baseContext,
        sequence = sequence,
      )
    ) {
      is StateMutationResult.Success -> ZoneRuleResult.Success(
        state = mutation.newState,
        value = newOrder,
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

  internal fun findCardLocation(
    state: GameState,
    cardId: CardInstanceId,
  ): AreaRef? {
    for ((playerId, player) in state.players) {
      for (area in CARD_AREAS) {
        if (areaState(player, area).cards.contains(cardId)) {
          return AreaRef(playerId, area)
        }
      }
    }
    return null
  }

  internal fun validateCardDestination(
    state: GameState,
    destination: AreaRef,
    movingCards: List<CardInstanceId>,
    cardCatalog: CardCatalog?,
  ): String? {
    val player = state.players[destination.player]
      ?: return "Destination player ${destination.player} does not exist"

    if (destination.area !in CARD_AREAS) {
      return "Cards cannot be moved to ${destination.area}"
    }

    val destinationState = areaState(player, destination.area)
    if (destinationState.dons.isNotEmpty()) {
      return "${destination.area} contains DON objects and cannot receive cards"
    }

    val existingAfterRemoval = destinationState.cards.count { it !in movingCards }
    val finalSize = existingAfterRemoval + movingCards.size

    if (destination.area == GameArea.LEADER_AREA && finalSize > 1) {
      return "LEADER_AREA can contain only one card"
    }

    if (destination.area == GameArea.STAGE_AREA && finalSize > 1) {
      return "STAGE_AREA can contain only one card"
    }

    val requiredCategory = when (destination.area) {
      GameArea.LEADER_AREA -> CardCategory.LEADER
      GameArea.CHARACTER_AREA -> CardCategory.CHARACTER
      GameArea.STAGE_AREA -> CardCategory.STAGE
      else -> null
    }

    if (requiredCategory != null) {
      val catalog = cardCatalog
        ?: return "CardCatalog is required to validate entry into ${destination.area}"

      for (cardId in movingCards) {
        val card = state.cards[cardId]
          ?: return "Card $cardId does not exist"

        val category = catalog.find(card.number)?.definition?.category
          ?: return "Card definition '${card.number}' is missing from CardCatalog"

        if (category != requiredCategory) {
          return "Card $cardId has category $category and cannot enter ${destination.area}"
        }
      }
    }

    return null
  }

  internal fun validateFace(
    destination: AreaRef,
    face: com.lucasalfare.floptcg.core.CardFace?,
  ): String? {
    if (face == com.lucasalfare.floptcg.core.CardFace.FACE_UP &&
      destination.area in setOf(GameArea.DECK, GameArea.LIFE_AREA)
    ) {
      return "${destination.area} cards must remain face-down"
    }
    return null
  }

  internal fun validateSelectionOrder(
    selection: SelectionResult,
    cardIds: List<CardInstanceId>,
  ): String? {
    if (selection.objectKind != CardObjectKind.CARD || selection.dons.isNotEmpty()) {
      return "The operation requires a CARD selection"
    }

    if (selection.cards != cardIds) {
      return "The supplied card order must match the resolved selection order"
    }

    if (selection.orderChooser != null &&
      cardIds.size > 1 &&
      selection.orderedBy != selection.orderChooser
    ) {
      return "The order_chooser decision has not been completed"
    }

    return null
  }

  internal fun areaState(
    player: PlayerState,
    area: GameArea,
  ) = when (area) {
    GameArea.DECK -> player.deck
    GameArea.DON_DECK -> player.donDeck
    GameArea.HAND -> player.hand
    GameArea.TRASH -> player.trash
    GameArea.LEADER_AREA -> player.leaderArea
    GameArea.CHARACTER_AREA -> player.characterArea
    GameArea.STAGE_AREA -> player.stageArea
    GameArea.COST_AREA -> player.costArea
    GameArea.LIFE_AREA -> player.lifeArea
  }

  companion object {
    internal val CARD_AREAS = setOf(
      GameArea.DECK,
      GameArea.HAND,
      GameArea.TRASH,
      GameArea.LEADER_AREA,
      GameArea.CHARACTER_AREA,
      GameArea.STAGE_AREA,
      GameArea.LIFE_AREA,
    )
  }
}
