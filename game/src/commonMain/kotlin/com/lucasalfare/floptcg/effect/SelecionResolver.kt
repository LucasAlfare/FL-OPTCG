package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DecisionId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.fcl.model.CardObjectKind
import com.lucasalfare.floptcg.fcl.model.Information
import com.lucasalfare.floptcg.fcl.model.PlayerRole
import com.lucasalfare.floptcg.fcl.model.Quantity
import com.lucasalfare.floptcg.fcl.model.QuantityKind
import com.lucasalfare.floptcg.fcl.model.Reference
import com.lucasalfare.floptcg.fcl.model.ResolutionStep
import com.lucasalfare.floptcg.fcl.model.ResolutionStepKind
import com.lucasalfare.floptcg.fcl.model.Selection
import com.lucasalfare.floptcg.fcl.model.Value
import com.lucasalfare.floptcg.player.DecisionRequest
import com.lucasalfare.floptcg.player.DecisionRequestContent
import com.lucasalfare.floptcg.player.DecisionValidationResult
import com.lucasalfare.floptcg.player.DecisionValidator
import com.lucasalfare.floptcg.player.OrderableItem
import com.lucasalfare.floptcg.player.PlayerDecision
import com.lucasalfare.floptcg.player.RequestVisibility

sealed interface SelectionResolution {
  data class Completed(val selection: SelectionResult) : SelectionResolution

  class AwaitingDecision internal constructor(
    val request: DecisionRequest,
    internal val pending: PendingSelectionDecision,
  ) : SelectionResolution
}

internal sealed interface SelectionCandidate {
  data class Card(val id: CardInstanceId) : SelectionCandidate
  data class Don(val id: DonInstanceId) : SelectionCandidate
}

internal data class SelectionMetadata(
  val stepId: String,
  val objectKind: CardObjectKind,
  val information: Information?,
  val informationStep: String?,
  val chooser: PlayerId?,
  val orderChooser: PlayerId?,
  val areas: List<ResolvedReference.Area>,
  val occurrenceSequence: Long?,
)

internal sealed interface PendingSelectionDecision {
  data class Membership(
    val candidates: List<SelectionCandidate>,
    val minimum: Int,
    val maximum: Int,
    val metadata: SelectionMetadata,
    val context: EffectContext,
  ) : PendingSelectionDecision

  data class Ordering(
    val selection: SelectionResult,
  ) : PendingSelectionDecision
}

private data class CandidateCollection(
  val candidates: List<SelectionCandidate>,
  val areas: List<ResolvedReference.Area>,
)

/**
 * Resolves target sets and temporary information without changing GameState.
 * A decision-id factory is required only when a player decision must be requested.
 */
class SelectionResolver(
  private val referenceResolver: ReferenceResolver = ReferenceResolver(),
  private val valueEvaluator: ValueEvaluator = ValueEvaluator(referenceResolver),
  private val conditionEvaluator: ConditionEvaluator = ConditionEvaluator(referenceResolver, valueEvaluator),
  private val decisionIdFactory: (() -> DecisionId)? = null,
) {
  fun resolveSelect(
    step: ResolutionStep,
    context: EffectContext,
  ): EvaluationResult<SelectionResolution> {
    if (step.kind != ResolutionStepKind.SELECT) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "resolveSelect requires a SELECT step")
    }

    val objectKind = step.objectKind ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "SELECT '${step.id}' has no object kind",
    )
    val quantity = step.quantity ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "SELECT '${step.id}' has no quantity",
    )

    val candidatesResult = collectCandidates(
      areas = step.areas,
      objectKind = objectKind,
      filter = step.filter,
      context = context,
    )
    if (candidatesResult !is EvaluationResult.Success) return candidatesResult.asFailure()
    val collection = candidatesResult.value

    val maximumCountResult = resolveMaximumSelectionCount(quantity, context, collection.candidates.size)
    if (maximumCountResult !is EvaluationResult.Success) return maximumCountResult.asFailure()
    val maximumPossibleSelection = maximumCountResult.value

    val needsMembershipChoice = when (quantity.mode) {
      QuantityKind.FIXED, QuantityKind.DYNAMIC -> maximumPossibleSelection > 0 && maximumPossibleSelection < collection.candidates.size
      QuantityKind.UP_TO -> maximumPossibleSelection > 0 && collection.candidates.isNotEmpty()
      QuantityKind.ALL -> false
    }
    val requiresInformationChooser = step.information == Information.LOOKED_BY_CHOOSER ||
            step.information == Information.REVEALED_TO_CHOOSER

    val chooserResult: EvaluationResult<PlayerId?> = when {
      step.chooser != null -> resolvePlayer(step.chooser, context, "SELECT.chooser")
      needsMembershipChoice || requiresInformationChooser -> resolveDefaultChooser(context)
      else -> success(null)
    }
    if (chooserResult !is EvaluationResult.Success) return chooserResult.asFailure()
    val chooser = chooserResult.value

    val orderChooserResult: EvaluationResult<PlayerId?> = if (step.orderChooser != null && maximumPossibleSelection > 1) {
      resolvePlayer(step.orderChooser, context, "SELECT.order_chooser")
    } else {
      success(null)
    }
    if (orderChooserResult !is EvaluationResult.Success) return orderChooserResult.asFailure()

    val metadata = SelectionMetadata(
      stepId = step.id,
      objectKind = objectKind,
      information = step.information,
      informationStep = step.informationStep,
      chooser = chooser,
      orderChooser = orderChooserResult.value,
      areas = collection.areas,
      occurrenceSequence = context.resolutionSequence,
    )

    return when (quantity.mode) {
      QuantityKind.ALL -> completeSelection(
        collection.candidates,
        metadata,
        context,
      )

      QuantityKind.FIXED, QuantityKind.DYNAMIC -> {
        val exactCountResult = resolveExactSelectionCount(quantity, context)
        if (exactCountResult !is EvaluationResult.Success) return exactCountResult.asFailure()
        val exactCount = exactCountResult.value
        if (collection.candidates.size < exactCount) {
          return failure(
            EvaluationErrorCode.INVALID_CONTEXT,
            "SELECT '${step.id}' requires exactly $exactCount objects, but only ${collection.candidates.size} eligible objects exist",
          )
        }
        if (exactCount == collection.candidates.size || exactCount == 0) {
          completeSelection(collection.candidates.take(exactCount), metadata, context)
        } else {
          val recipient = chooser ?: return failure(
            EvaluationErrorCode.MISSING_CONTEXT,
            "SELECT '${step.id}' requires a chooser for its membership decision",
          )
          requestMembershipDecision(
            candidates = collection.candidates,
            minimum = exactCount,
            maximum = exactCount,
            recipient = recipient,
            metadata = metadata,
            context = context,
          )
        }
      }

      QuantityKind.UP_TO -> {
        val maximum = maximumPossibleSelection
        if (maximum == 0 || collection.candidates.isEmpty()) {
          completeSelection(emptyList(), metadata, context)
        } else {
          val recipient = chooser ?: return failure(
            EvaluationErrorCode.MISSING_CONTEXT,
            "SELECT '${step.id}' requires a chooser for its UP_TO decision",
          )
          requestMembershipDecision(
            candidates = collection.candidates,
            minimum = 0,
            maximum = maximum,
            recipient = recipient,
            metadata = metadata,
            context = context,
          )
        }
      }
    }
  }

  fun resolveSelect(
    selection: Selection,
    stepId: String,
    context: EffectContext,
  ): EvaluationResult<SelectionResolution> = resolveSelect(
    ResolutionStep(
      id = stepId,
      kind = ResolutionStepKind.SELECT,
      objectKind = selection.objectKind,
      areas = selection.areas,
      filter = selection.filter,
      quantity = selection.quantity,
      chooser = selection.chooser,
      information = selection.information,
      informationStep = selection.informationStep,
      orderChooser = selection.orderChooser,
    ),
    context,
  )

  /** Resumes a membership or ordering request previously returned by resolveSelect. */
  fun resumeDecision(
    awaiting: SelectionResolution.AwaitingDecision,
    decision: PlayerDecision,
  ): EvaluationResult<SelectionResolution> {
    when (val validation = DecisionValidator.validate(awaiting.request, decision)) {
      is DecisionValidationResult.Invalid -> return failure(
        EvaluationErrorCode.INVALID_CONTEXT,
        "Invalid selection decision: ${validation.reason}",
      )
      DecisionValidationResult.Valid -> Unit
    }

    return when (val pending = awaiting.pending) {
      is PendingSelectionDecision.Membership -> {
        val chosenCandidates = when (val payload = decision.payload) {
          is com.lucasalfare.floptcg.player.DecisionPayload.CardSelection -> {
            val selected = payload.cardIds.toSet()
            pending.candidates.filter { it is SelectionCandidate.Card && it.id in selected }
          }
          is com.lucasalfare.floptcg.player.DecisionPayload.DonSelection -> {
            val selected = payload.donIds.toSet()
            pending.candidates.filter { it is SelectionCandidate.Don && it.id in selected }
          }
          else -> return failure(
            EvaluationErrorCode.INVALID_CONTEXT,
            "Membership request received an incompatible decision payload",
          )
        }

        val selectionResult = buildSelection(chosenCandidates, pending.metadata, pending.context)
        if (selectionResult !is EvaluationResult.Success) return selectionResult.asFailure()
        continueWithOrdering(selectionResult.value)
      }

      is PendingSelectionDecision.Ordering -> {
        val payload = decision.payload as? com.lucasalfare.floptcg.player.DecisionPayload.OrderedItems
          ?: return failure(
            EvaluationErrorCode.INVALID_CONTEXT,
            "Ordering request received an incompatible decision payload",
          )
        val orderedSelection = when {
          pending.selection.cards.isNotEmpty() -> {
            val orderedIds = payload.items.mapNotNull { (it as? OrderableItem.Card)?.cardId }
            if (orderedIds.size != payload.items.size) {
              return failure(EvaluationErrorCode.INVALID_CONTEXT, "Ordering payload mixes CARD and DON objects")
            }
            pending.selection.copy(cards = orderedIds, orderedBy = decision.player)
          }
          pending.selection.dons.isNotEmpty() -> {
            val orderedIds = payload.items.mapNotNull { (it as? OrderableItem.Don)?.donId }
            if (orderedIds.size != payload.items.size) {
              return failure(EvaluationErrorCode.INVALID_CONTEXT, "Ordering payload mixes CARD and DON objects")
            }
            pending.selection.copy(dons = orderedIds, orderedBy = decision.player)
          }
          else -> pending.selection.copy(orderedBy = decision.player)
        }
        success(SelectionResolution.Completed(orderedSelection))
      }
    }
  }

  /** Examines the first N cards of one ordered area. The area itself is never changed. */
  fun resolveLook(
    step: ResolutionStep,
    context: EffectContext,
  ): EvaluationResult<LookResult> {
    val references = when {
      step.area != null && step.areas != null -> return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "LOOK '${step.id}' cannot define both area and areas",
      )
      step.area != null -> listOf(step.area)
      else -> step.areas ?: return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "LOOK '${step.id}' has no area",
      )
    }
    if (references.size != 1) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "LOOK '${step.id}' must identify exactly one area")
    }
    val areaResult = resolveArea(references.single(), context)
    if (areaResult !is EvaluationResult.Success) return areaResult.asFailure()
    val area = areaResult.value
    val areaState = context.gameState.players[area.player]?.areaState(area.area) ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "LOOK area ${area.area} does not exist for player ${area.player}",
    )
    if (areaState.dons.isNotEmpty()) {
      return failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
        "LOOK '${step.id}' requires an ordered CARD area, but ${area.area} contains DON objects",
      )
    }

    val quantity = step.quantity ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "LOOK '${step.id}' has no quantity",
    )
    val limitResult = resolveQuantityLimit(quantity, context)
    if (limitResult !is EvaluationResult.Success) return limitResult.asFailure()
    val count = minOf(limitResult.value, areaState.cards.size.toLong()).toInt()

    val viewerResult = if (step.chooser != null) {
      resolvePlayer(step.chooser, context, "LOOK.viewer")
    } else {
      resolveDefaultChooser(context)
    }
    if (viewerResult !is EvaluationResult.Success) return viewerResult.asFailure()

    val cards = areaState.cards.take(count)
    if (cards.distinct().size != cards.size) {
      return failure(EvaluationErrorCode.INVALID_CONTEXT, "LOOK '${step.id}' encountered a duplicated card instance in its area")
    }
    if (cards.any { it !in context.gameState.cards }) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "LOOK '${step.id}' encountered a missing card instance")
    }

    return success(
      LookResult(
        cards = cards,
        stepId = step.id,
        viewedBy = viewerResult.value,
        area = area,
        occurrenceSequence = context.resolutionSequence,
      ),
    )
  }

  /**
   * Resolves REVEAL from a prior SELECT or LOOK. This only creates information metadata;
   * it does not move cards or alter their face/zone state.
   */
  fun resolveReveal(
    step: ResolutionStep,
    context: EffectContext,
  ): EvaluationResult<RevealResult> {
    if (step.selection != null && step.lookStep != null) {
      return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "REVEAL '${step.id}' cannot reference both a selection and a LOOK step",
      )
    }

    val cardsResult = when {
      step.selection != null -> {
        val selection = context.selections[step.selection] ?: return failure(
          EvaluationErrorCode.SELECTION_NOT_FOUND,
          "REVEAL '${step.id}' references unknown selection '${step.selection}'",
        )
        if (selection.objectKind == CardObjectKind.DON || selection.dons.isNotEmpty()) {
          return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "REVEAL currently accepts CARD selections only")
        }
        if (selection.cards.isEmpty() && selection.objectKind == null) {
          return failure(EvaluationErrorCode.INVALID_CONTEXT, "REVEAL cannot infer the kind of an empty legacy selection")
        }
        success(selection.cards)
      }
      step.lookStep != null -> {
        val look = context.looks[step.lookStep] ?: return failure(
          EvaluationErrorCode.REFERENCE_NOT_FOUND,
          "REVEAL '${step.id}' references unknown LOOK '${step.lookStep}'",
        )
        success(look.cards)
      }
      else -> return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "REVEAL '${step.id}' must reference a prior selection or LOOK step",
      )
    }
    val cards = cardsResult.value
    if (cards.distinct().size != cards.size || cards.any { it !in context.gameState.cards }) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "REVEAL '${step.id}' contains an invalid card instance")
    }

    val recipients = if (step.recipients.isNullOrEmpty()) {
      context.gameState.players.keys.toSet()
    } else {
      val resolved = linkedSetOf<PlayerId>()
      for (recipientReference in step.recipients.orEmpty()) {
        val playerResult = resolvePlayer(recipientReference, context, "REVEAL.recipient")
        if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
        if (playerResult.value !in context.gameState.players) {
          return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "REVEAL recipient ${playerResult.value} is not in GameState")
        }
        resolved += playerResult.value
      }
      resolved
    }
    if (recipients.isEmpty()) {
      return failure(EvaluationErrorCode.MISSING_CONTEXT, "REVEAL '${step.id}' has no authorized recipients")
    }

    return success(
      RevealResult(
        cards = cards,
        recipients = recipients,
        isPublic = recipients.containsAll(context.gameState.players.keys),
      ),
    )
  }

  /** Computes REMAINDER at execution time, preserving the original LOOK order. */
  fun resolveRemainder(
    step: ResolutionStep,
    context: EffectContext,
  ): EvaluationResult<SelectionResult> {
    if (step.kind != ResolutionStepKind.REMAINDER) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "resolveRemainder requires a REMAINDER step")
    }
    val lookStepId = step.lookStep ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "REMAINDER '${step.id}' has no look_step reference",
    )
    val look = context.looks[lookStepId] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "REMAINDER '${step.id}' references unknown or not-yet-resolved LOOK '$lookStepId'",
    )
    val lookedArea = look.area ?: return failure(
      EvaluationErrorCode.INVALID_CONTEXT,
      "LOOK '$lookStepId' has no area metadata required by REMAINDER",
    )
    val viewer = look.viewedBy ?: return failure(
      EvaluationErrorCode.INVALID_CONTEXT,
      "LOOK '$lookStepId' has no viewer metadata required by REMAINDER",
    )

    val currentSequence = context.resolutionSequence
    val lookSequence = look.occurrenceSequence
    if (currentSequence != null && lookSequence != null && lookSequence >= currentSequence) {
      return failure(EvaluationErrorCode.INVALID_CONTEXT, "REMAINDER cannot reference a future LOOK")
    }

    val areaState = context.gameState.players[lookedArea.player]?.areaState(lookedArea.area) ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "REMAINDER area ${lookedArea.area} no longer exists for player ${lookedArea.player}",
    )
    val currentCards = areaState.cards.toSet()

    val excluded = linkedSetOf<CardInstanceId>()
    for (selectionId in step.excluding.orEmpty()) {
      val selection = context.selections[selectionId] ?: return failure(
        EvaluationErrorCode.SELECTION_NOT_FOUND,
        "REMAINDER '${step.id}' references unknown or not-yet-resolved selection '$selectionId'",
      )
      if (selection.objectKind == CardObjectKind.DON || selection.dons.isNotEmpty()) {
        return failure(
          EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
          "REMAINDER exclusion '$selectionId' contains DON objects; only CARD selections can exclude looked cards",
        )
      }
      val selectionSequence = selection.occurrenceSequence
      if (lookSequence != null && selectionSequence != null && selectionSequence <= lookSequence) {
        return failure(
          EvaluationErrorCode.INVALID_CONTEXT,
          "REMAINDER exclusion '$selectionId' was not selected after LOOK '$lookStepId'",
        )
      }
      if (currentSequence != null && selectionSequence != null && selectionSequence >= currentSequence) {
        return failure(EvaluationErrorCode.INVALID_CONTEXT, "REMAINDER cannot reference a future selection '$selectionId'")
      }
      if (selection.cards.any { it !in look.cards }) {
        return failure(
          EvaluationErrorCode.INVALID_CONTEXT,
          "REMAINDER exclusion '$selectionId' contains cards that were not part of LOOK '$lookStepId'",
        )
      }
      excluded += selection.cards
    }

    val remaining = look.cards.filter { cardId ->
      cardId !in excluded &&
              cardId !in look.movedCardIds &&
              cardId in currentCards &&
              cardId in context.gameState.cards
    }

    return success(
      SelectionResult(
        cards = remaining,
        stepId = step.id,
        information = Information.LOOKED_BY_CHOOSER,
        chooser = viewer,
        areas = listOf(lookedArea),
        informationRecipients = setOf(viewer),
        isPublicInformation = false,
        occurrenceSequence = currentSequence,
        objectKind = CardObjectKind.CARD,
      ),
    )
  }

  /** Stores a completed selection in the immutable effect context for later references. */
  fun registerSelection(context: EffectContext, selection: SelectionResult): EffectContext {
    val id = requireNotNull(selection.stepId) { "SelectionResult.stepId is required for registration" }
    return context.copy(selections = context.selections + (id to selection))
  }

  /** Stores a LOOK result and grants effect evaluation access to the cards for this resolving effect. */
  fun registerLook(context: EffectContext, look: LookResult): EffectContext {
    val id = requireNotNull(look.stepId) { "LookResult.stepId is required for registration" }
    return context.copy(
      looks = context.looks + (id to look),
      readableHiddenCards = context.readableHiddenCards + look.cards,
    )
  }

  /** Stores REVEAL metadata and makes those cards readable in this effect-resolution context. */
  fun registerReveal(context: EffectContext, stepId: String, reveal: RevealResult): EffectContext = context.copy(
    reveals = context.reveals + (stepId to reveal),
    readableHiddenCards = context.readableHiddenCards + reveal.cards,
  )

  /**
   * Must be called by a later movement resolver whenever a card moves after a LOOK.
   * The original LOOK snapshot is retained; REMAINDER uses this history plus the live area.
   */
  fun recordMovement(context: EffectContext, cardId: CardInstanceId): EffectContext = context.copy(
    looks = context.looks.mapValues { (_, look) ->
      if (cardId in look.cards) look.copy(movedCardIds = look.movedCardIds + cardId) else look
    },
  )

  private fun collectCandidates(
    areas: List<Reference>?,
    objectKind: CardObjectKind,
    filter: com.lucasalfare.floptcg.fcl.model.Condition?,
    context: EffectContext,
  ): EvaluationResult<CandidateCollection> {
    if (areas.isNullOrEmpty()) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "SELECT must identify at least one area")
    }

    val resolvedAreas = mutableListOf<ResolvedReference.Area>()
    val candidates = mutableListOf<SelectionCandidate>()
    val seenCards = linkedSetOf<CardInstanceId>()
    val seenDons = linkedSetOf<DonInstanceId>()

    for (areaReference in areas) {
      val areaResult = resolveArea(areaReference, context)
      if (areaResult !is EvaluationResult.Success) return areaResult.asFailure()
      val area = areaResult.value
      if (area !in resolvedAreas) resolvedAreas += area
      val areaState = context.gameState.players[area.player]?.areaState(area.area) ?: return failure(
        EvaluationErrorCode.REFERENCE_NOT_FOUND,
        "Area ${area.area} does not exist for player ${area.player}",
      )

      when (objectKind) {
        CardObjectKind.CARD -> for (cardId in areaState.cards) {
          if (!seenCards.add(cardId)) continue
          if (cardId !in context.gameState.cards) {
            return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Card instance $cardId is missing from GameState")
          }
          val candidateContext = context.copy(candidate = ContextObject.Card(cardId))
          if (filter != null) {
            val matches = conditionEvaluator.evaluate(filter, candidateContext)
            if (matches !is EvaluationResult.Success) return matches.asFailure()
            if (!matches.value) continue
          }
          candidates += SelectionCandidate.Card(cardId)
        }

        CardObjectKind.DON -> for (donId in areaState.dons) {
          if (!seenDons.add(donId)) continue
          if (donId !in context.gameState.dons) {
            return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "DON instance $donId is missing from GameState")
          }
          val candidateContext = context.copy(candidate = ContextObject.Don(donId))
          if (filter != null) {
            val matches = conditionEvaluator.evaluate(filter, candidateContext)
            if (matches !is EvaluationResult.Success) return matches.asFailure()
            if (!matches.value) continue
          }
          candidates += SelectionCandidate.Don(donId)
        }
      }
    }

    return success(CandidateCollection(candidates, resolvedAreas))
  }

  private fun resolveMaximumSelectionCount(
    quantity: Quantity,
    context: EffectContext,
    availableCount: Int,
  ): EvaluationResult<Int> {
    val result = when (quantity.mode) {
      QuantityKind.ALL -> success(availableCount)
      QuantityKind.FIXED, QuantityKind.DYNAMIC -> resolveExactSelectionCount(quantity, context)
      QuantityKind.UP_TO -> {
        val value = quantity.maximum ?: quantity.value ?: return failure(
          EvaluationErrorCode.INVALID_EXPRESSION,
          "UP_TO quantity requires maximum or value",
        )
        resolveCountValue(value, context)
      }
    }
    return result.map { count -> minOf(count, availableCount) }
  }

  private fun resolveExactSelectionCount(
    quantity: Quantity,
    context: EffectContext,
  ): EvaluationResult<Int> {
    val value = when (quantity.mode) {
      QuantityKind.FIXED -> quantity.value
      QuantityKind.DYNAMIC -> quantity.dynamic ?: quantity.value
      else -> null
    } ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${quantity.mode} quantity requires a value",
    )
    return resolveCountValue(value, context)
  }

  private fun resolveQuantityLimit(
    quantity: Quantity,
    context: EffectContext,
  ): EvaluationResult<Long> {
    if (quantity.mode == QuantityKind.ALL) return success(Long.MAX_VALUE)
    val value = when (quantity.mode) {
      QuantityKind.FIXED -> quantity.value
      QuantityKind.UP_TO -> quantity.maximum ?: quantity.value
      QuantityKind.DYNAMIC -> quantity.dynamic ?: quantity.value
      QuantityKind.ALL -> null
    } ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${quantity.mode} LOOK quantity requires a value",
    )
    val evaluated = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (evaluated !is EvaluationResult.Success) return evaluated.asFailure()
    val number = evaluated.value as? Number ?: return failure(
      EvaluationErrorCode.VALUE_TYPE_MISMATCH,
      "LOOK quantity must evaluate to a number",
    )
    val count = number.toLong()
    if (count < 0L) return failure(EvaluationErrorCode.INVALID_EXPRESSION, "LOOK quantity cannot be negative")
    return success(count)
  }

  private fun resolveCountValue(value: Value, context: EffectContext): EvaluationResult<Int> {
    val evaluated = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (evaluated !is EvaluationResult.Success) return evaluated.asFailure()
    val number = evaluated.value as? Number ?: return failure(
      EvaluationErrorCode.VALUE_TYPE_MISMATCH,
      "Selection quantity must evaluate to a number",
    )
    val count = number.toLong()
    if (count < 0L || count > Int.MAX_VALUE.toLong()) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Selection quantity is outside the supported range")
    }
    return success(count.toInt())
  }

  private fun resolveArea(
    reference: Reference,
    context: EffectContext,
  ): EvaluationResult<ResolvedReference.Area> {
    val result = referenceResolver.resolve(reference, context)
    if (result !is EvaluationResult.Success) return result.asFailure()
    val area = result.value as? ResolvedReference.Area ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
      "Selection area reference must resolve to an AREA",
    )
    if (area.player !in context.gameState.players) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Area owner ${area.player} is not in GameState")
    }
    return success(area)
  }

  private fun resolvePlayer(
    reference: Reference,
    context: EffectContext,
    label: String,
  ): EvaluationResult<PlayerId> {
    val result = referenceResolver.resolve(reference, context)
    if (result !is EvaluationResult.Success) return result.asFailure()
    val player = result.value as? ResolvedReference.Player ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
      "$label must resolve to a PLAYER",
    )
    if (player.id !in context.gameState.players) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "$label resolved to a player outside GameState")
    }
    return success(player.id)
  }

  private fun resolveDefaultChooser(context: EffectContext): EvaluationResult<PlayerId> {
    val roles = listOf(
      PlayerRole.CHOOSER,
      PlayerRole.EXECUTOR,
      PlayerRole.ACTIVATOR,
      PlayerRole.YOU,
      PlayerRole.CONTEXT_PLAYER,
    )
    for (role in roles) {
      val result = referenceResolver.resolvePlayerRole(role, context)
      if (result is EvaluationResult.Success && result.value in context.gameState.players) {
        return success(result.value)
      }
    }
    return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "No chooser player is available; supply SELECT.chooser or a CHOOSER/EXECUTOR/ACTIVATOR/YOU role",
    )
  }

  private fun completeSelection(
    candidates: List<SelectionCandidate>,
    metadata: SelectionMetadata,
    context: EffectContext,
  ): EvaluationResult<SelectionResolution> {
    val selectionResult = buildSelection(candidates, metadata, context)
    if (selectionResult !is EvaluationResult.Success) return selectionResult.asFailure()
    return continueWithOrdering(selectionResult.value)
  }

  private fun buildSelection(
    candidates: List<SelectionCandidate>,
    metadata: SelectionMetadata,
    context: EffectContext,
  ): EvaluationResult<SelectionResult> {
    val cards = candidates.mapNotNull { (it as? SelectionCandidate.Card)?.id }
    val dons = candidates.mapNotNull { (it as? SelectionCandidate.Don)?.id }
    val recipients = when (metadata.information) {
      null, Information.FACE_DOWN_UNVERIFIABLE -> emptySet()
      Information.PUBLIC_INFORMATION -> context.gameState.players.keys.toSet()
      Information.OWNER_PRIVATE_INFORMATION -> buildSet {
        cards.forEach { id -> context.gameState.cards[id]?.owner?.let(::add) }
        dons.forEach { id -> context.gameState.dons[id]?.owner?.let(::add) }
      }
      Information.LOOKED_BY_CHOOSER, Information.REVEALED_TO_CHOOSER -> {
        val chooser = metadata.chooser ?: return failure(
          EvaluationErrorCode.MISSING_CONTEXT,
          "${metadata.information} requires a resolved chooser",
        )
        setOf(chooser)
      }
    }

    return success(
      SelectionResult(
        cards = cards,
        dons = dons,
        stepId = metadata.stepId,
        information = metadata.information,
        informationStep = metadata.informationStep,
        chooser = metadata.chooser,
        orderChooser = metadata.orderChooser,
        areas = metadata.areas,
        informationRecipients = recipients,
        isPublicInformation = metadata.information == Information.PUBLIC_INFORMATION,
        occurrenceSequence = metadata.occurrenceSequence,
        objectKind = metadata.objectKind,
      ),
    )
  }

  private fun continueWithOrdering(selection: SelectionResult): EvaluationResult<SelectionResolution> {
    val chooser = selection.orderChooser
    if (chooser == null || selection.size <= 1) {
      return success(SelectionResolution.Completed(selection))
    }

    val items = when {
      selection.cards.isNotEmpty() -> selection.cards.map { OrderableItem.Card(it) }
      selection.dons.isNotEmpty() -> selection.dons.map { OrderableItem.Don(it) }
      else -> emptyList()
    }
    val requestResult = createRequest(
      recipient = chooser,
      content = DecisionRequestContent.OrderItems(items, "Choose the order of the selected objects."),
      visibility = RequestVisibility.RECIPIENT_ONLY,
      contextLabel = selection.stepId ?: "selection_order",
    )
    if (requestResult !is EvaluationResult.Success) return requestResult.asFailure()
    return success(
      SelectionResolution.AwaitingDecision(
        request = requestResult.value,
        pending = PendingSelectionDecision.Ordering(selection),
      ),
    )
  }

  private fun requestMembershipDecision(
    candidates: List<SelectionCandidate>,
    minimum: Int,
    maximum: Int,
    recipient: PlayerId,
    metadata: SelectionMetadata,
    context: EffectContext,
  ): EvaluationResult<SelectionResolution> {
    val description = "Select between $minimum and $maximum eligible object(s)."
    val content = when {
      candidates.firstOrNull() is SelectionCandidate.Card -> DecisionRequestContent.SelectCards(
        options = candidates.map { (it as SelectionCandidate.Card).id },
        minCount = minimum,
        maxCount = maximum,
        description = description,
      )
      candidates.firstOrNull() is SelectionCandidate.Don -> DecisionRequestContent.SelectDons(
        options = candidates.map { (it as SelectionCandidate.Don).id },
        minCount = minimum,
        maxCount = maximum,
        description = description,
      )
      else -> return failure(EvaluationErrorCode.INVALID_CONTEXT, "Cannot request a choice from an empty candidate set")
    }
    val visibility = if (metadata.information == Information.PUBLIC_INFORMATION) {
      RequestVisibility.PUBLIC
    } else {
      RequestVisibility.RECIPIENT_ONLY
    }
    val requestResult = createRequest(recipient, content, visibility, metadata.stepId)
    if (requestResult !is EvaluationResult.Success) return requestResult.asFailure()
    return success(
      SelectionResolution.AwaitingDecision(
        request = requestResult.value,
        pending = PendingSelectionDecision.Membership(
          candidates = candidates,
          minimum = minimum,
          maximum = maximum,
          metadata = metadata,
          context = context,
        ),
      ),
    )
  }

  private fun createRequest(
    recipient: PlayerId,
    content: DecisionRequestContent,
    visibility: RequestVisibility,
    contextLabel: String,
  ): EvaluationResult<DecisionRequest> {
    val id = decisionIdFactory?.invoke() ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "A DecisionId factory must be supplied to SelectionResolver when a player decision is required",
    )
    return success(
      DecisionRequest(
        decisionId = id,
        recipient = recipient,
        content = content,
        visibility = visibility,
        contextLabel = contextLabel,
      ),
    )
  }
}
