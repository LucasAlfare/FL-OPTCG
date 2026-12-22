package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.*
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.event.GameEventContext
import com.lucasalfare.floptcg.event.GameEventSequence
import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.player.*
import com.lucasalfare.floptcg.rules.*
import com.lucasalfare.floptcg.state.*

internal data class PreparedPayment(
  val index: Int,
  val payment: Payment,
  val payer: PlayerId,
  val chooser: PlayerId?,
  val areas: List<AreaRef>,
)

internal sealed interface PaymentObject {
  data class Card(val id: CardInstanceId) : PaymentObject
  data class Don(val id: DonInstanceId) : PaymentObject
}

internal sealed interface PendingPaymentDecision {
  val request: DecisionRequest

  data class Optional(
    override val request: DecisionRequest,
    val paymentIndex: Int,
  ) : PendingPaymentDecision

  data class Selection(
    val awaiting: SelectionResolution.AwaitingDecision,
    val prepared: PreparedPayment,
    val requestedQuantity: Int,
  ) : PendingPaymentDecision {
    override val request: DecisionRequest
      get() = awaiting.request
  }

  data class DonMinus(
    override val request: DecisionRequest,
    val prepared: PreparedPayment,
    val requestedQuantity: Int,
    val targetQuantity: Int,
  ) : PendingPaymentDecision

  data class LifeQuantity(
    override val request: DecisionRequest,
    val prepared: PreparedPayment,
    val maximumAtRequest: Int,
  ) : PendingPaymentDecision
}

private data class EvaluatedQuantity(
  val mode: QuantityKind,
  val amount: Int,
)

private sealed interface PaymentStepOutcome {
  data class Applied(
    val state: GameState,
    val context: EffectContext,
    val receipt: PaymentReceipt,
    val events: List<GameEvent>,
    val incompleteReason: String? = null,
  ) : PaymentStepOutcome

  data class Awaiting(val pending: PendingPaymentDecision) : PaymentStepOutcome
  data class Impossible(val reason: String) : PaymentStepOutcome
  data class Invalid(val reason: String) : PaymentStepOutcome
}

class PaymentResolver(
  private val eventContext: GameEventContext,
  private val eventSequence: GameEventSequence,
  private val decisionIdFactory: (() -> DecisionId)? = null,
  private val referenceResolver: ReferenceResolver = ReferenceResolver(),
  private val valueEvaluator: ValueEvaluator = ValueEvaluator(referenceResolver),
  private val conditionEvaluator: ConditionEvaluator = ConditionEvaluator(referenceResolver, valueEvaluator),
  private val donRules: DonRules = DonRules(),
  private val movementRules: CardMovementRules = CardMovementRules(),
  private val deckRules: DeckRules = DeckRules(movementRules),
  private val selectionResolver: SelectionResolver = SelectionResolver(
    referenceResolver,
    valueEvaluator,
    conditionEvaluator,
    decisionIdFactory,
  ),
) {
  fun prepare(
    payments: List<Payment>,
    context: EffectContext,
  ): PaymentPreparationResult {
    val violations = GameStateInvariant.check(context.gameState)
    if (violations.isNotEmpty()) {
      return PaymentPreparationResult.Invalid(
        violations.joinToString { "${it.code}: ${it.message}" },
      )
    }

    val prepared = mutableListOf<PreparedPayment>()
    for ((index, payment) in payments.withIndex()) {
      when (val result = preparePayment(index, payment, context)) {
        is EvaluationResult.Success -> prepared += result.value
        is EvaluationResult.Failure -> return PaymentPreparationResult.Invalid(
          "Payment $index: ${result.error.code}: ${result.error.message}",
        )
      }
    }

    for (payment in prepared) {
      when (val result = preflight(payment, context)) {
        is EvaluationResult.Failure -> return PaymentPreparationResult.Invalid(
          "Payment ${payment.index}: ${result.error.code}: ${result.error.message}",
        )

        is EvaluationResult.Success -> result.value?.let { reason ->
          return PaymentPreparationResult.ImpossibleBeforeActivation(payment.index, reason)
        }
      }
    }

    return PaymentPreparationResult.Ready(
      PaymentFrame(
        preparedPayments = prepared,
        effectContext = context,
        paymentIndex = 0,
        pendingDecision = null,
        acceptedOptionalPayments = emptySet(),
        receipts = emptyList(),
        activationAlreadyOccurred = false,
        terminal = false,
      ),
    )
  }

  fun processNext(
    state: GameState,
    paymentFrame: PaymentFrame,
    decision: PlayerDecision? = null,
    activationAlreadyOccurred: Boolean = paymentFrame.activationAlreadyOccurred,
  ): PaymentResult {
    var currentState = state
    var currentContext = paymentFrame.effectContext.copy(gameState = state)
    var frame = copyFrame(
      paymentFrame,
      currentState,
      currentContext,
      activationAlreadyOccurred,
    )
    val events = mutableListOf<GameEvent>()

    val stateViolations = GameStateInvariant.check(state)
    if (stateViolations.isNotEmpty()) {
      val invalid = copyFrame(
        frame,
        currentState,
        currentContext,
        activationAlreadyOccurred,
        pending = null,
        terminal = true,
      )
      return PaymentResult.Invalid(
        state,
        invalid,
        stateViolations.joinToString { "${it.code}: ${it.message}" },
        events,
      )
    }

    if (frame.terminal) {
      return PaymentResult.Invalid(state, frame, "PaymentFrame is already terminal", events)
    }
    if (frame.pendingDecision == null && decision != null) {
      return PaymentResult.Invalid(state, frame, "A decision was supplied without a pending payment request", events)
    }
    val initialPendingDecision = frame.pendingDecision
    if (initialPendingDecision != null && decision == null) {
      return PaymentResult.AwaitingDecision(state, frame, initialPendingDecision.request, events)
    }

    fun consume(outcome: PaymentStepOutcome): PaymentResult? {
      return when (outcome) {
        is PaymentStepOutcome.Awaiting -> {
          frame = copyFrame(
            frame, currentState, currentContext, activationAlreadyOccurred,
            pending = outcome.pending,
          )
          PaymentResult.AwaitingDecision(currentState, frame, outcome.pending.request, events)
        }

        is PaymentStepOutcome.Impossible -> terminalImpossible(
          currentState, frame, outcome.reason, activationAlreadyOccurred, events,
        )

        is PaymentStepOutcome.Invalid -> {
          val terminal = copyFrame(
            frame, currentState, currentContext, activationAlreadyOccurred,
            pending = null, terminal = true,
          )
          PaymentResult.Invalid(currentState, terminal, outcome.reason, events)
        }

        is PaymentStepOutcome.Applied -> {
          val completedIndex = frame.paymentIndex
          currentState = outcome.state
          currentContext = outcome.context.copy(gameState = outcome.state)
          events += outcome.events
          frame = copyFrame(
            frame,
            currentState,
            currentContext,
            activationAlreadyOccurred,
            pending = null,
            paymentIndex = completedIndex + 1,
            receipts = frame.receipts + outcome.receipt.withPaymentIndex(completedIndex),
            terminal = outcome.incompleteReason != null,
          )
          outcome.incompleteReason?.let { reason ->
            PaymentResult.BecameImpossible(currentState, frame, completedIndex, reason, events)
          }
        }
      }
    }

    frame.pendingDecision?.let { pending ->
      val answer = requireNotNull(decision)
      when (pending) {
        is PendingPaymentDecision.Optional -> {
          when (val validation = DecisionValidator.validate(pending.request, answer)) {
            is DecisionValidationResult.Invalid -> return PaymentResult.Invalid(
              currentState, frame, "Invalid optional-payment decision: ${validation.reason}", events,
            )

            DecisionValidationResult.Valid -> Unit
          }
          val accepted = (answer.payload as? DecisionPayload.AcceptOrDecline)?.accepted ?: return PaymentResult.Invalid(
            currentState,
            frame,
            "Invalid optional-payment payload",
            events
          )
          if (!accepted) {
            val terminal = copyFrame(
              frame, currentState, currentContext, activationAlreadyOccurred,
              pending = null, terminal = true,
            )
            return PaymentResult.Declined(currentState, terminal, pending.paymentIndex, events)
          }
          frame = copyFrame(
            frame,
            currentState,
            currentContext,
            activationAlreadyOccurred,
            pending = null,
            acceptedOptionalPayments = frame.acceptedOptionalPayments + pending.paymentIndex,
          )
        }

        is PendingPaymentDecision.Selection -> {
          when (val validation = DecisionValidator.validate(pending.request, answer)) {
            is DecisionValidationResult.Invalid -> return PaymentResult.Invalid(
              currentState, frame, "Invalid payment-selection decision: ${validation.reason}", events,
            )

            DecisionValidationResult.Valid -> Unit
          }
          val outcome = resumeSelection(
            currentState, currentContext, pending, answer, activationAlreadyOccurred,
          )
          consume(outcome)?.let { return it }
        }

        is PendingPaymentDecision.DonMinus -> {
          when (val validation = DecisionValidator.validate(pending.request, answer)) {
            is DecisionValidationResult.Invalid -> return PaymentResult.Invalid(
              currentState, frame, "Invalid DON_MINUS decision: ${validation.reason}", events,
            )

            DecisionValidationResult.Valid -> Unit
          }
          val outcome = resumeDonMinus(
            currentState, currentContext, pending, answer, activationAlreadyOccurred,
          )
          consume(outcome)?.let { return it }
        }

        is PendingPaymentDecision.LifeQuantity -> {
          when (val validation = DecisionValidator.validate(pending.request, answer)) {
            is DecisionValidationResult.Invalid -> return PaymentResult.Invalid(
              currentState, frame, "Invalid Life-quantity decision: ${validation.reason}", events,
            )

            DecisionValidationResult.Valid -> Unit
          }
          val quantity = (answer.payload as? DecisionPayload.QuantityChoice)?.value ?: return PaymentResult.Invalid(
            currentState,
            frame,
            "Invalid Life-quantity payload",
            events
          )
          val outcome = applyLifeQuantity(
            currentState,
            currentContext,
            pending.prepared,
            quantity,
            pending.maximumAtRequest,
            activationAlreadyOccurred,
          )
          consume(outcome)?.let { return it }
        }
      }
    }

    while (frame.paymentIndex < frame.preparedPayments.size) {
      val prepared = frame.preparedPayments[frame.paymentIndex]
      if (prepared.payment.optional == true && frame.paymentIndex !in frame.acceptedOptionalPayments) {
        val request = createRequest(
          recipient = prepared.payer,
          content = DecisionRequestContent.OptionalPayment("Accept or decline this payment."),
          visibility = RequestVisibility.RECIPIENT_ONLY,
          contextLabel = "payment_${prepared.index}_optional",
        ) ?: return PaymentResult.Invalid(
          currentState,
          copyFrame(frame, currentState, currentContext, activationAlreadyOccurred, terminal = true),
          "A DecisionId factory is required for optional payments",
          events,
        )
        frame = copyFrame(
          frame,
          currentState,
          currentContext,
          activationAlreadyOccurred,
          pending = PendingPaymentDecision.Optional(request, prepared.index),
        )
        return PaymentResult.AwaitingDecision(currentState, frame, request, events)
      }

      val outcome = when (prepared.payment.kind) {
        PaymentKind.REST_DON, PaymentKind.REST_CARD, PaymentKind.TRASH_HAND_CARD, PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND, PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> {
          if (prepared.payment.kind == PaymentKind.REST_CARD && prepared.payment.subject != null) {
            restSource(currentState, currentContext, prepared, activationAlreadyOccurred)
          } else {
            startSelection(currentState, currentContext, prepared, activationAlreadyOccurred)
          }
        }

        PaymentKind.DON_MINUS -> startDonMinus(
          currentState, currentContext, prepared,
        )

        PaymentKind.ADD_LIFE_TO_HAND -> startLifePayment(
          currentState, currentContext, prepared, activationAlreadyOccurred,
        )
      }
      consume(outcome)?.let { return it }
    }

    frame = copyFrame(
      frame,
      currentState,
      currentContext,
      activationAlreadyOccurred,
      pending = null,
      terminal = true,
    )
    return PaymentResult.Completed(currentState, frame, events)
  }

  private fun preparePayment(
    index: Int,
    payment: Payment,
    context: EffectContext,
  ): EvaluationResult<PreparedPayment> {
    val payerReference = payment.payer ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${payment.kind} requires payer",
    )
    if (payerReference.kind != ReferenceForm.PLAYER) {
      return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Payment payer must be a PLAYER reference")
    }
    val payer = resolvePlayer(payerReference, context, "payment.payer")
    if (payer !is EvaluationResult.Success) return payer.asFailure()

    return when (payment.kind) {
      PaymentKind.REST_CARD -> {
        val direct = payment.subject != null
        val selection = payment.selection != null
        if (direct == selection) {
          return failure(
            EvaluationErrorCode.INVALID_EXPRESSION,
            "REST_CARD requires exactly one of subject or selection",
          )
        }
        if (direct) {
          if (payment.subject?.kind != ReferenceForm.SOURCE || payment.quantity != null) {
            return failure(
              EvaluationErrorCode.INVALID_EXPRESSION,
              "Direct REST_CARD requires subject = SOURCE and forbids quantity",
            )
          }
          success(PreparedPayment(index, payment, payer.value, null, emptyList()))
        } else {
          if (payment.quantity != null) {
            return failure(EvaluationErrorCode.INVALID_EXPRESSION, "REST_CARD selection forbids payment.quantity")
          }
          prepareSelection(index, payment, payer.value, context)
        }
      }

      PaymentKind.REST_DON, PaymentKind.DON_MINUS, PaymentKind.TRASH_HAND_CARD, PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND, PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> {
        if (payment.subject != null || payment.quantity != null || payment.selection == null) {
          return failure(EvaluationErrorCode.INVALID_EXPRESSION, "${payment.kind} requires selection only")
        }
        prepareSelection(index, payment, payer.value, context)
      }

      PaymentKind.ADD_LIFE_TO_HAND -> {
        if (payment.subject != null || payment.selection != null || payment.quantity == null) {
          return failure(EvaluationErrorCode.INVALID_EXPRESSION, "ADD_LIFE_TO_HAND requires quantity only")
        }
        when (val quantity = evaluateQuantity(payment.quantity, context)) {
          is EvaluationResult.Failure -> quantity
          is EvaluationResult.Success -> success(PreparedPayment(index, payment, payer.value, payer.value, emptyList()))
        }
      }
    }
  }

  private fun prepareSelection(
    index: Int,
    payment: Payment,
    payer: PlayerId,
    context: EffectContext,
  ): EvaluationResult<PreparedPayment> {
    val selection = payment.selection ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${payment.kind} requires selection",
    )
    val expectedObject = if (payment.kind == PaymentKind.REST_DON || payment.kind == PaymentKind.DON_MINUS) {
      CardObjectKind.DON
    } else {
      CardObjectKind.CARD
    }
    if (selection.objectKind != expectedObject) {
      return failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
        "${payment.kind} selection.object must be $expectedObject",
      )
    }
    if (selection.informationStep != null || selection.orderChooser != null) {
      return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "Payment selections do not support information_step or order_chooser",
      )
    }
    val quantity = selection.quantity ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${payment.kind} requires selection.quantity",
    )
    if (quantity.mode != QuantityKind.FIXED) {
      return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "${payment.kind} selection quantity must be FIXED",
      )
    }
    val evaluated = evaluateQuantity(quantity, context)
    if (evaluated !is EvaluationResult.Success) return evaluated.asFailure()
    if (payment.kind in SINGLE_CARD_SELECTION_PAYMENTS && evaluated.value.amount != 1) {
      return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "${payment.kind} requires FIXED 1",
      )
    }

    val chooserReference = selection.chooser ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${payment.kind} selection requires chooser",
    )
    if (chooserReference.kind != ReferenceForm.PLAYER) {
      return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Payment chooser must be a PLAYER reference")
    }
    val chooser = resolvePlayer(chooserReference, context, "payment.selection.chooser")
    if (chooser !is EvaluationResult.Success) return chooser.asFailure()
    val information = selection.information ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "Payment selection requires information",
    )
    val areas = resolveAreas(selection, payer, context)
    if (areas !is EvaluationResult.Success) return areas.asFailure()
    validateSelectionAreas(payment.kind, payer, chooser.value, information, areas.value)?.let {
      return failure(EvaluationErrorCode.INVALID_CONTEXT, it)
    }

    return success(PreparedPayment(index, payment, payer, chooser.value, areas.value))
  }

  private fun validateSelectionAreas(
    kind: PaymentKind,
    payer: PlayerId,
    chooser: PlayerId,
    information: Information,
    areas: List<AreaRef>,
  ): String? {
    if (areas.isEmpty() || areas.distinct().size != areas.size || areas.any { it.player != payer }) {
      return "$kind requires distinct, non-empty areas belonging to the payer"
    }
    val expectedInformation = when (kind) {
      PaymentKind.REST_DON, PaymentKind.DON_MINUS, PaymentKind.REST_CARD, PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> Information.PUBLIC_INFORMATION
      PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> Information.OWNER_PRIVATE_INFORMATION
      PaymentKind.TRASH_HAND_CARD -> null
      PaymentKind.ADD_LIFE_TO_HAND -> return "ADD_LIFE_TO_HAND does not use a selection"
    }
    if (expectedInformation != null && information != expectedInformation) {
      return "$kind requires $expectedInformation"
    }
    if (information == Information.OWNER_PRIVATE_INFORMATION && chooser != payer) {
      return "OWNER_PRIVATE_INFORMATION requires the payer to choose from their own private area"
    }
    if (information in setOf(Information.LOOKED_BY_CHOOSER, Information.REVEALED_TO_CHOOSER)) {
      return "$kind payment selection cannot reference prior LOOK or REVEAL information"
    }
    if (areas.any { it.area in SECRET_CARD_AREAS } && information == Information.PUBLIC_INFORMATION) {
      return "$kind cannot declare a secret area selection as PUBLIC_INFORMATION"
    }

    val allowedAreas = when (kind) {
      PaymentKind.REST_DON -> areas.size == 1 && areas.single().area == GameArea.COST_AREA
      PaymentKind.DON_MINUS -> areas.all { it.area in DON_MINUS_AREAS }
      PaymentKind.REST_CARD -> areas.all { it.area in RESTABLE_CARD_AREAS }
      PaymentKind.TRASH_HAND_CARD -> areas.size == 1 && areas.single().area == GameArea.HAND
      PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> areas.size == 1 && areas.single().area == GameArea.HAND && chooser == payer
      PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> areas.size == 1 && areas.single().area == GameArea.CHARACTER_AREA && chooser == payer
      PaymentKind.ADD_LIFE_TO_HAND -> false
    }
    return if (allowedAreas) null else "$kind references an unauthorized payer area or chooser"
  }

  private fun resolveAreas(
    selection: Selection,
    payer: PlayerId,
    context: EffectContext,
  ): EvaluationResult<List<AreaRef>> {
    if (selection.areas.isNullOrEmpty()) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Payment selection requires non-empty areas")
    }
    val resolved = mutableListOf<AreaRef>()
    for (reference in selection.areas) {
      if (reference.kind != ReferenceForm.AREA) {
        return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Payment selection areas must be AREA references")
      }
      val result = referenceResolver.resolve(reference, context)
      if (result !is EvaluationResult.Success) return result.asFailure()
      val area = result.value as? ResolvedReference.Area ?: return failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
        "Payment selection area did not resolve to AREA",
      )
      if (area.player != payer) {
        return failure(EvaluationErrorCode.INVALID_CONTEXT, "Payment selection area must belong to payer $payer")
      }
      resolved += AreaRef(area.player, area.area)
    }
    if (resolved.distinct().size != resolved.size) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Payment selection contains duplicate areas")
    }
    return success(resolved)
  }

  private fun preflight(
    prepared: PreparedPayment,
    context: EffectContext,
  ): EvaluationResult<String?> {
    val state = context.gameState
    if (prepared.payment.kind == PaymentKind.REST_CARD && prepared.payment.subject != null) {
      return success(validateRestSource(state, context, prepared))
    }
    if (prepared.payment.kind == PaymentKind.ADD_LIFE_TO_HAND) {
      val quantity = evaluateQuantity(prepared.payment.quantity!!, context)
      if (quantity !is EvaluationResult.Success) return quantity.asFailure()
      if (quantity.value.mode == QuantityKind.UP_TO) return success(null)
      val available = state.players[prepared.payer]?.lifeArea?.cards?.size ?: 0
      return if (available < quantity.value.amount) {
        success("ADD_LIFE_TO_HAND requires ${quantity.value.amount} Life card(s), but only $available remain")
      } else {
        success(null)
      }
    }

    val candidates = collectEligible(prepared, state, context)
    if (candidates !is EvaluationResult.Success) return candidates.asFailure()
    if (prepared.payment.kind == PaymentKind.DON_MINUS) return success(null)

    val quantity = evaluateQuantity(prepared.payment.selection!!.quantity!!, context)
    if (quantity !is EvaluationResult.Success) return quantity.asFailure()
    val available = candidates.value.size
    return if (available < quantity.value.amount) {
      success("${prepared.payment.kind} requires ${quantity.value.amount} eligible object(s), but only $available are available")
    } else {
      success(null)
    }
  }

  private fun startSelection(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    val currentContext = selectionContext(prepared, state, context)
    val quantity = evaluateQuantity(prepared.payment.selection!!.quantity!!, currentContext)
    if (quantity !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${quantity.asFailure().error.code}: ${quantity.asFailure().error.message}")
    }
    val requested = quantity.value.amount
    val candidates = collectEligible(prepared, state, currentContext)
    if (candidates !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${candidates.asFailure().error.code}: ${candidates.asFailure().error.message}")
    }
    if (candidates.value.size < requested) {
      if (!activationAlreadyOccurred) {
        return PaymentStepOutcome.Impossible(
          "${prepared.payment.kind} became impossible before activation: requires $requested, has ${candidates.value.size}",
        )
      }
      return applyObjects(
        state,
        currentContext,
        prepared,
        candidates.value,
        requested,
        "${prepared.payment.kind} became impossible during payment; paid the maximum available (${candidates.value.size} of $requested)",
        activationAlreadyOccurred,
      )
    }

    val selection = prepared.payment.selection!!.copy(
      filter = paymentFilter(prepared.payment.kind, prepared.payment.selection.filter),
    )
    return when (val resolution = selectionResolver.resolveSelect(
      selection,
      paymentStepId(prepared.index),
      currentContext,
    )) {
      is EvaluationResult.Failure -> PaymentStepOutcome.Invalid(
        "${resolution.error.code}: ${resolution.error.message}",
      )

      is EvaluationResult.Success -> when (val result = resolution.value) {
        is SelectionResolution.Completed -> applyResolvedSelection(
          state, currentContext, prepared, result.selection, requested, activationAlreadyOccurred,
        )

        is SelectionResolution.AwaitingDecision -> PaymentStepOutcome.Awaiting(
          PendingPaymentDecision.Selection(result, prepared, requested),
        )
      }
    }
  }

  private fun resumeSelection(
    state: GameState,
    context: EffectContext,
    pending: PendingPaymentDecision.Selection,
    decision: PlayerDecision,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    val resumed = selectionResolver.resumeDecision(pending.awaiting, decision)
    if (resumed !is EvaluationResult.Success) {
      val error = (resumed as EvaluationResult.Failure).error
      return PaymentStepOutcome.Invalid("${error.code}: ${error.message}")
    }
    return when (val result = resumed.value) {
      is SelectionResolution.AwaitingDecision -> PaymentStepOutcome.Awaiting(
        PendingPaymentDecision.Selection(result, pending.prepared, pending.requestedQuantity),
      )

      is SelectionResolution.Completed -> applyResolvedSelection(
        state,
        selectionContext(pending.prepared, state, context),
        pending.prepared,
        result.selection,
        pending.requestedQuantity,
        activationAlreadyOccurred,
      )
    }
  }

  private fun applyResolvedSelection(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
    selection: SelectionResult,
    requested: Int,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    val selected = selectionObjects(selection)
    val eligible = collectEligible(prepared, state, context)
    if (eligible !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${eligible.asFailure().error.code}: ${eligible.asFailure().error.message}")
    }
    val eligibleSet = eligible.value.toSet()
    val selectionStillLegal =
      selected.size == requested && selected.distinct().size == selected.size && selected.all { it in eligibleSet }

    if (!selectionStillLegal) {
      if (eligible.value.size < requested) {
        if (!activationAlreadyOccurred) {
          return PaymentStepOutcome.Impossible(
            "${prepared.payment.kind} became impossible before activation: requires $requested, has ${eligible.value.size}",
          )
        }
        return applyObjects(
          state,
          context,
          prepared,
          eligible.value,
          requested,
          "${prepared.payment.kind} became impossible during payment; paid the maximum available (${eligible.value.size} of $requested)",
          activationAlreadyOccurred,
        )
      }
      return startSelection(state, context, prepared, activationAlreadyOccurred)
    }

    return applyObjects(
      state,
      context,
      prepared,
      selected,
      requested,
      activationAlreadyOccurred = activationAlreadyOccurred
    )
  }

  private fun startDonMinus(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
  ): PaymentStepOutcome {
    val currentContext = selectionContext(prepared, state, context)
    val quantity = evaluateQuantity(prepared.payment.selection!!.quantity!!, currentContext)
    if (quantity !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${quantity.asFailure().error.code}: ${quantity.asFailure().error.message}")
    }
    val requested = quantity.value.amount
    val candidates = collectEligible(prepared, state, currentContext)
    if (candidates !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${candidates.asFailure().error.code}: ${candidates.asFailure().error.message}")
    }
    val donIds = candidates.value.mapNotNull { (it as? PaymentObject.Don)?.id }
    val target = minOf(requested, donIds.size)
    if (donIds.size <= target) {
      return applyObjects(state, currentContext, prepared, donIds.map { PaymentObject.Don(it) }, requested)
    }
    val request = createRequest(
      recipient = requireNotNull(prepared.chooser),
      content = DecisionRequestContent.SelectDons(
        options = donIds,
        minCount = target,
        maxCount = target,
        description = "Choose $target DON!! to return to your DON!! Deck.",
      ),
      visibility = RequestVisibility.PUBLIC,
      contextLabel = "payment_${prepared.index}_don_minus",
    ) ?: return PaymentStepOutcome.Invalid("A DecisionId factory is required for DON_MINUS selection")
    return PaymentStepOutcome.Awaiting(
      PendingPaymentDecision.DonMinus(request, prepared, requested, target),
    )
  }

  private fun resumeDonMinus(
    state: GameState,
    context: EffectContext,
    pending: PendingPaymentDecision.DonMinus,
    decision: PlayerDecision,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    when (val validation = DecisionValidator.validate(pending.request, decision)) {
      is DecisionValidationResult.Invalid -> return PaymentStepOutcome.Invalid(
        "Invalid DON_MINUS decision: ${validation.reason}",
      )

      DecisionValidationResult.Valid -> Unit
    }
    val chosen = (decision.payload as? DecisionPayload.DonSelection)?.donIds
      ?: return PaymentStepOutcome.Invalid("DON_MINUS requires a DON selection")
    val currentContext = selectionContext(pending.prepared, state, context)
    val eligible = collectEligible(pending.prepared, state, currentContext)
    if (eligible !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${eligible.asFailure().error.code}: ${eligible.asFailure().error.message}")
    }
    val eligibleIds = eligible.value.mapNotNull { (it as? PaymentObject.Don)?.id }
    val chosenStillLegal =
      chosen.size == pending.targetQuantity && chosen.distinct().size == chosen.size && chosen.all { it in eligibleIds }

    if (!chosenStillLegal) {
      if (eligibleIds.size < pending.targetQuantity) {
        if (!activationAlreadyOccurred) {
          return PaymentStepOutcome.Impossible(
            "DON_MINUS became impossible before activation: requires ${pending.targetQuantity}, has ${eligibleIds.size}",
          )
        }
        return applyObjects(
          state,
          currentContext,
          pending.prepared,
          eligibleIds.map { PaymentObject.Don(it) },
          pending.requestedQuantity,
          "DON_MINUS became impossible during payment; returned the maximum available (${eligibleIds.size} of ${pending.targetQuantity})",
          activationAlreadyOccurred,
        )
      }
      return startDonMinus(state, currentContext, pending.prepared)
    }

    return applyObjects(
      state,
      currentContext,
      pending.prepared,
      chosen.map { PaymentObject.Don(it) },
      pending.requestedQuantity,
    )
  }

  private fun restSource(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    val reason = validateRestSource(state, context, prepared)
    if (reason != null) {
      return if (activationAlreadyOccurred) {
        PaymentStepOutcome.Applied(
          state,
          context,
          PaymentReceipt(-1, PaymentKind.REST_CARD, prepared.payer, 1, 0),
          emptyList(),
          "REST_CARD SOURCE became impossible during payment: $reason",
        )
      } else {
        PaymentStepOutcome.Impossible(reason)
      }
    }
    val source = context.source
    return when (val mutation = GameStateMutator.setCardState(
      state, source, CardState.RESTED, eventContext, eventSequence,
    )) {
      is StateMutationResult.Success -> PaymentStepOutcome.Applied(
        mutation.newState,
        context.copy(gameState = mutation.newState),
        PaymentReceipt(-1, PaymentKind.REST_CARD, prepared.payer, 1, 1, selectedCards = listOf(source)),
        mutation.events,
      )

      is StateMutationResult.Impossible -> if (activationAlreadyOccurred) {
        PaymentStepOutcome.Applied(
          state,
          context,
          PaymentReceipt(-1, PaymentKind.REST_CARD, prepared.payer, 1, 0),
          emptyList(),
          "REST_CARD SOURCE became impossible during payment: ${mutation.reason}",
        )
      } else {
        PaymentStepOutcome.Impossible(mutation.reason)
      }

      is StateMutationResult.Invalid -> PaymentStepOutcome.Invalid(
        mutation.violations.joinToString { "${it.code}: ${it.message}" },
      )
    }
  }

  private fun validateRestSource(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
  ): String? {
    val source = state.cards[context.source] ?: return "REST_CARD SOURCE instance is no longer available"
    val location = findCardLocation(state, context.source) ?: return "REST_CARD SOURCE is no longer in a card area"
    if (location.player != prepared.payer || location.area !in RESTABLE_CARD_AREAS) {
      return "REST_CARD SOURCE must be in payer's Leader, Character, or Stage Area"
    }
    if (source.controller != prepared.payer) return "REST_CARD SOURCE is not controlled by payer"
    if (source.state != CardState.ACTIVE) return "REST_CARD SOURCE is not active"
    return null
  }

  private fun startLifePayment(
    state: GameState,
    context: EffectContext,
    prepared: PreparedPayment,
    activationAlreadyOccurred: Boolean,
  ): PaymentStepOutcome {
    val quantity = evaluateQuantity(prepared.payment.quantity!!, context.copy(gameState = state))
    if (quantity !is EvaluationResult.Success) {
      return PaymentStepOutcome.Invalid("${quantity.asFailure().error.code}: ${quantity.asFailure().error.message}")
    }
    val available = state.players[prepared.payer]?.lifeArea?.cards?.size ?: 0
    if (quantity.value.mode == QuantityKind.UP_TO) {
      val maximum = minOf(quantity.value.amount, available)
      if (maximum == 0) return applyLifeQuantity(state, context, prepared, 0, 0, activationAlreadyOccurred)
      val request = createRequest(
        recipient = prepared.payer,
        content = DecisionRequestContent.ChooseQuantity(
          minValue = 0,
          maxValue = maximum,
          description = "Choose how many top Life card(s) to add to your Hand.",
        ),
        visibility = RequestVisibility.RECIPIENT_ONLY,
        contextLabel = "payment_${prepared.index}_life_quantity",
      ) ?: return PaymentStepOutcome.Invalid(
        "A DecisionId factory is required for ADD_LIFE_TO_HAND UP_TO",
      )
      return PaymentStepOutcome.Awaiting(
        PendingPaymentDecision.LifeQuantity(request, prepared, maximum),
      )
    }

    val requested = quantity.value.amount
    if (available < requested) {
      if (!activationAlreadyOccurred) {
        return PaymentStepOutcome.Impossible(
          "ADD_LIFE_TO_HAND requires $requested Life card(s), but only $available remain",
        )
      }
      return applyLifeQuantity(
        state,
        context,
        prepared,
        available,
        requested,
        activationAlreadyOccurred,
        "ADD_LIFE_TO_HAND became impossible during payment; moved the maximum available ($available of $requested)",
      )
    }
    return applyLifeQuantity(state, context, prepared, requested, requested, activationAlreadyOccurred)
  }

  private fun applyLifeQuantity(
    initialState: GameState,
    initialContext: EffectContext,
    prepared: PreparedPayment,
    quantity: Int,
    requested: Int,
    activationAlreadyOccurred: Boolean,
    incompleteReason: String? = null,
  ): PaymentStepOutcome {
    val available = initialState.players[prepared.payer]?.lifeArea?.cards?.size ?: 0
    if (quantity < 0) return PaymentStepOutcome.Invalid("Life payment quantity cannot be negative")
    if (quantity > available) {
      if (!activationAlreadyOccurred) {
        return PaymentStepOutcome.Impossible(
          "ADD_LIFE_TO_HAND became impossible before activation: requested $quantity, has $available",
        )
      }
      return applyLifeQuantity(
        initialState,
        initialContext,
        prepared,
        available,
        requested,
        activationAlreadyOccurred,
        "ADD_LIFE_TO_HAND became impossible during payment; moved the maximum available ($available of $requested)",
      )
    }

    var state = initialState
    var context = initialContext
    val movements = mutableListOf<CardMovement>()
    val events = mutableListOf<GameEvent>()
    repeat(quantity) {
      val topLife = state.players[prepared.payer]?.lifeArea?.cards?.firstOrNull()
        ?: return PaymentStepOutcome.Invalid("Life area changed while applying ADD_LIFE_TO_HAND")
      when (val result = movementRules.moveCard(
        state = state,
        cardId = topLife,
        destination = AreaRef(prepared.payer, GameArea.HAND),
        baseContext = eventContext,
        sequence = eventSequence,
        sourceArea = AreaRef(prepared.payer, GameArea.LIFE_AREA),
        position = CardPosition.BOTTOM,
        effectContext = context,
        cardCatalog = context.cardCatalog,
      )) {
        is ZoneRuleResult.Failure -> return PaymentStepOutcome.Invalid(result.reason)
        is ZoneRuleResult.Success -> {
          state = result.state
          context = updateReadableAfterMovement(
            (result.effectContext ?: context).copy(gameState = result.state),
            result.value,
            prepared.payer,
          )
          movements += result.value
          events += result.events
        }
      }
    }

    return PaymentStepOutcome.Applied(
      state,
      context,
      PaymentReceipt(
        -1,
        PaymentKind.ADD_LIFE_TO_HAND,
        prepared.payer,
        requested,
        movements.size,
        movedCards = movements,
      ),
      events,
      incompleteReason,
    )
  }

  private fun applyObjects(
    initialState: GameState,
    initialContext: EffectContext,
    prepared: PreparedPayment,
    objects: List<PaymentObject>,
    requested: Int,
    incompleteReason: String? = null,
    activationAlreadyOccurred: Boolean = false,
  ): PaymentStepOutcome {
    val cardIds = objects.mapNotNull { (it as? PaymentObject.Card)?.id }
    val donIds = objects.mapNotNull { (it as? PaymentObject.Don)?.id }
    if (cardIds.isNotEmpty() && donIds.isNotEmpty()) {
      return PaymentStepOutcome.Invalid("A payment selection cannot mix CARD and DON objects")
    }
    if (objects.distinct().size != objects.size) {
      return PaymentStepOutcome.Invalid("Payment selection contains duplicate instances")
    }
    if (cardIds.isEmpty() && prepared.payment.kind in SINGLE_CARD_SELECTION_PAYMENTS && incompleteReason != null) {
      return PaymentStepOutcome.Applied(
        initialState,
        initialContext,
        receipt(prepared, requested, 0, emptyList(), emptyList(), emptyList()),
        emptyList(),
        incompleteReason,
      )
    }

    var state = initialState
    var context = initialContext.copy(gameState = initialState)
    val events = mutableListOf<GameEvent>()
    val movements = mutableListOf<CardMovement>()

    when (prepared.payment.kind) {
      PaymentKind.REST_DON -> {
        when (val result = donRules.setCostAreaDonState(state, prepared.payer, donIds, CardState.RESTED)) {
          is DonOperationResult.Failure -> return PaymentStepOutcome.Impossible(result.reason)
          is DonOperationResult.Success -> {
            state = result.state
            events += result.events
          }
        }
      }

      PaymentKind.REST_CARD -> {
        for (cardId in cardIds) {
          when (val mutation = GameStateMutator.setCardState(
            state, cardId, CardState.RESTED, eventContext, eventSequence,
          )) {
            is StateMutationResult.Success -> {
              state = mutation.newState
              events += mutation.events
            }

            is StateMutationResult.Impossible -> {
              val paid = cardIds.takeWhile { it != cardId }.size
              if (!activationAlreadyOccurred) return PaymentStepOutcome.Impossible(mutation.reason)
              return PaymentStepOutcome.Applied(
                state,
                context.copy(gameState = state),
                receipt(prepared, requested, paid, cardIds.take(paid), emptyList(), emptyList()),
                events,
                incompleteReason ?: "REST_CARD became impossible during payment: ${mutation.reason}",
              )
            }

            is StateMutationResult.Invalid -> return PaymentStepOutcome.Invalid(
              mutation.violations.joinToString { "${it.code}: ${it.message}" },
            )
          }
        }
      }

      PaymentKind.DON_MINUS -> {
        val selectedDonIds = donIds
        val canUseDonRules =
          prepared.areas.map { it.area }.toSet() == DON_MINUS_AREAS && prepared.payment.selection?.filter == null
        if (canUseDonRules) {
          when (val result = donRules.donMinus(
            state,
            prepared.payer,
            requested,
            selectedDonIds,
            eventContext,
            eventSequence,
          )) {
            is DonOperationResult.Failure -> return PaymentStepOutcome.Impossible(result.reason)
            is DonOperationResult.Success -> {
              state = result.state
              events += result.events
            }
          }
        } else {
          for (donId in selectedDonIds) {
            when (val mutation = GameStateMutator.moveDonToDeck(
              state, donId, prepared.payer, eventContext, eventSequence,
            )) {
              is StateMutationResult.Success -> {
                state = mutation.newState
                events += mutation.events
              }

              is StateMutationResult.Impossible -> return PaymentStepOutcome.Impossible(mutation.reason)
              is StateMutationResult.Invalid -> return PaymentStepOutcome.Invalid(
                mutation.violations.joinToString { "${it.code}: ${it.message}" },
              )
            }
          }
        }
      }

      PaymentKind.TRASH_HAND_CARD, PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND, PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> {
        val cardId = cardIds.singleOrNull()
          ?: return PaymentStepOutcome.Invalid("${prepared.payment.kind} requires exactly one selected card")
        val source = when (prepared.payment.kind) {
          PaymentKind.TRASH_HAND_CARD, PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> AreaRef(prepared.payer, GameArea.HAND)
          PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> AreaRef(prepared.payer, GameArea.CHARACTER_AREA)
          else -> error("Unreachable payment kind")
        }
        if (prepared.payment.kind == PaymentKind.TRASH_HAND_CARD) {
          when (val result = deckRules.trashFromHand(
            state = state,
            player = prepared.payer,
            cardIds = listOf(cardId),
            baseContext = eventContext,
            sequence = eventSequence,
            effectContext = context,
          )) {
            is ZoneRuleResult.Failure -> return PaymentStepOutcome.Impossible(result.reason)
            is ZoneRuleResult.Success -> {
              state = result.state
              context = (result.effectContext ?: context).copy(gameState = result.state)
              for (movement in result.value) {
                context = updateReadableAfterMovement(context, movement, null)
              }
              movements += result.value
              events += result.events
            }
          }
        } else {
          val result = when (prepared.payment.kind) {
            PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> movementRules.returnCard(
              state = state,
              cardId = cardId,
              baseContext = eventContext,
              sequence = eventSequence,
              sourceArea = source,
              effectContext = context,
              cardCatalog = context.cardCatalog,
            )

            PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> movementRules.moveCard(
              state = state,
              cardId = cardId,
              destination = AreaRef(prepared.payer, GameArea.DECK),
              baseContext = eventContext,
              sequence = eventSequence,
              sourceArea = source,
              position = CardPosition.BOTTOM,
              effectContext = context,
              cardCatalog = context.cardCatalog,
            )

            else -> return PaymentStepOutcome.Invalid("Unsupported single-card payment")
          }
          when (result) {
            is ZoneRuleResult.Failure -> return PaymentStepOutcome.Impossible(result.reason)
            is ZoneRuleResult.Success -> {
              state = result.state
              val ownerMayRead = if (prepared.payment.kind == PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND) {
                prepared.payer.takeIf { result.value.destination.player == it }
              } else {
                null
              }
              context = updateReadableAfterMovement(
                (result.effectContext ?: context).copy(gameState = result.state),
                result.value,
                ownerMayRead,
              )
              movements += result.value
              events += result.events
            }
          }
        }
      }

      PaymentKind.ADD_LIFE_TO_HAND -> return PaymentStepOutcome.Invalid(
        "ADD_LIFE_TO_HAND must use its quantity procedure",
      )
    }

    return PaymentStepOutcome.Applied(
      state,
      context.copy(gameState = state),
      receipt(prepared, requested, objects.size, cardIds, donIds, movements),
      events,
      incompleteReason,
    )
  }

  private fun collectEligible(
    prepared: PreparedPayment,
    state: GameState,
    context: EffectContext,
  ): EvaluationResult<List<PaymentObject>> {
    val selection = prepared.payment.selection ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "Payment has no selection",
    )
    val filter = paymentFilter(prepared.payment.kind, selection.filter)
    val candidateContext = selectionContext(prepared, state, context)
    val result = mutableListOf<PaymentObject>()

    for (area in prepared.areas) {
      val player = state.players[area.player] ?: return failure(
        EvaluationErrorCode.REFERENCE_NOT_FOUND,
        "Payment area player ${area.player} is missing",
      )
      when (selection.objectKind) {
        CardObjectKind.CARD -> for (cardId in cardsInArea(player, area.area)) {
          val card = state.cards[cardId] ?: return failure(
            EvaluationErrorCode.REFERENCE_NOT_FOUND,
            "Payment card $cardId is missing from GameState",
          )
          if (prepared.payment.kind in setOf(
              PaymentKind.REST_CARD,
              PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND,
            ) && card.controller != prepared.payer
          ) continue
          val matches = matchesFilter(filter, candidateContext.copy(candidate = ContextObject.Card(cardId)))
          if (matches !is EvaluationResult.Success) return matches.asFailure()
          if (matches.value) result += PaymentObject.Card(cardId)
        }

        CardObjectKind.DON -> for (donId in donsInArea(player, state, area.area, prepared.payment.kind)) {
          val don = state.dons[donId] ?: return failure(
            EvaluationErrorCode.REFERENCE_NOT_FOUND,
            "Payment DON!! $donId is missing from GameState",
          )
          if (don.owner != prepared.payer) continue
          val matches = matchesFilter(filter, candidateContext.copy(candidate = ContextObject.Don(donId)))
          if (matches !is EvaluationResult.Success) return matches.asFailure()
          if (matches.value) result += PaymentObject.Don(donId)
        }

        null -> return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Payment selection has no object kind")
      }
    }
    return success(result.distinct())
  }

  private fun matchesFilter(
    filter: Condition?,
    context: EffectContext,
  ): EvaluationResult<Boolean> = if (filter == null) success(true) else conditionEvaluator.evaluate(filter, context)

  private fun paymentFilter(kind: PaymentKind, supplied: Condition?): Condition? {
    val mandatory = when (kind) {
      PaymentKind.REST_DON, PaymentKind.REST_CARD -> propertyCondition(PropertyName.STATE, "ACTIVE")
      PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> propertyCondition(PropertyName.CATEGORY, "CHARACTER")
      else -> null
    }
    return when {
      supplied == null -> mandatory
      mandatory == null -> supplied
      else -> Condition(all = listOf(supplied, mandatory))
    }
  }

  private fun propertyCondition(property: PropertyName, value: String) = Condition(
    test = TestKind.PROPERTY_COMPARE,
    subject = Reference(ReferenceForm.CANDIDATE),
    property = property,
    operator = CompareOperator.EQ,
    value = Value(literal = LiteralValue.Str(value)),
  )

  private fun selectionContext(
    prepared: PreparedPayment,
    state: GameState,
    context: EffectContext,
  ): EffectContext {
    val privateHand: Set<CardInstanceId> =
      if (prepared.chooser == prepared.payer && prepared.areas.any { it.area == GameArea.HAND }) {
        state.players[prepared.payer]?.hand?.cards.orEmpty().toSet()
      } else {
        emptySet()
      }
    return context.copy(
      gameState = state,
      readableHiddenCards = context.readableHiddenCards + privateHand,
    )
  }

  private fun updateReadableAfterMovement(
    context: EffectContext,
    movement: CardMovement,
    privateReader: PlayerId?,
  ): EffectContext {
    val remaining = context.readableHiddenCards - movement.previousId - movement.currentId
    val owner = context.gameState.cards[movement.currentId]?.owner
    val readable = if (privateReader != null && owner == privateReader) {
      remaining + movement.currentId
    } else {
      remaining
    }
    return context.copy(readableHiddenCards = readable)
  }

  private fun evaluateQuantity(
    quantity: Quantity,
    context: EffectContext,
  ): EvaluationResult<EvaluatedQuantity> {
    val value = when (quantity.mode) {
      QuantityKind.FIXED -> quantity.value
      QuantityKind.UP_TO -> quantity.maximum
      QuantityKind.DYNAMIC -> quantity.dynamic
      QuantityKind.ALL -> return failure(
        EvaluationErrorCode.INVALID_EXPRESSION,
        "ALL is not permitted in a payment",
      )
    } ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "${quantity.mode} payment quantity is missing its value",
    )
    val evaluated = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (evaluated !is EvaluationResult.Success) return evaluated.asFailure()
    val number = evaluated.value as? Number ?: return failure(
      EvaluationErrorCode.VALUE_TYPE_MISMATCH,
      "Payment quantity must evaluate to an integer",
    )
    val amount = number.toLong()
    if (amount < 0L || amount > Int.MAX_VALUE.toLong()) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Payment quantity is outside the supported range")
    }
    if (quantity.mode == QuantityKind.FIXED && amount == 0L) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "FIXED payment quantity must be positive")
    }
    return success(EvaluatedQuantity(quantity.mode, amount.toInt()))
  }

  private fun resolvePlayer(
    reference: Reference,
    context: EffectContext,
    label: String,
  ): EvaluationResult<PlayerId> {
    val result = referenceResolver.resolve(reference, context)
    if (result !is EvaluationResult.Success) return result.asFailure()
    val player = (result.value as? ResolvedReference.Player)?.id ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
      "$label must resolve to a PLAYER",
    )
    if (player !in context.gameState.players) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "$label resolved to a player outside GameState")
    }
    return success(player)
  }

  private fun cardsInArea(player: PlayerState, area: GameArea): List<CardInstanceId> = when (area) {
    GameArea.DECK -> player.deck.cards
    GameArea.HAND -> player.hand.cards
    GameArea.TRASH -> player.trash.cards
    GameArea.LEADER_AREA -> player.leaderArea.cards
    GameArea.CHARACTER_AREA -> player.characterArea.cards
    GameArea.STAGE_AREA -> player.stageArea.cards
    GameArea.LIFE_AREA -> player.lifeArea.cards
    GameArea.DON_DECK, GameArea.COST_AREA -> emptyList()
  }

  private fun donsInArea(
    player: PlayerState,
    state: GameState,
    area: GameArea,
    kind: PaymentKind,
  ): List<DonInstanceId> = when (area) {
    GameArea.COST_AREA -> player.costArea.dons
    GameArea.LEADER_AREA -> if (kind == PaymentKind.DON_MINUS) {
      player.leaderArea.cards.flatMap { state.cards[it]?.attachedDon.orEmpty() }
    } else emptyList()

    GameArea.CHARACTER_AREA -> if (kind == PaymentKind.DON_MINUS) {
      player.characterArea.cards.flatMap { state.cards[it]?.attachedDon.orEmpty() }
    } else emptyList()

    else -> emptyList()
  }

  private fun findCardLocation(state: GameState, cardId: CardInstanceId): AreaRef? {
    for ((playerId, player) in state.players) {
      for (area in CARD_AREAS) {
        if (cardId in cardsInArea(player, area)) return AreaRef(playerId, area)
      }
    }
    return null
  }

  private fun selectionObjects(selection: SelectionResult): List<PaymentObject> =
    selection.cards.map { PaymentObject.Card(it) } + selection.dons.map { PaymentObject.Don(it) }

  private fun receipt(
    prepared: PreparedPayment,
    requested: Int,
    paid: Int,
    cards: List<CardInstanceId>,
    dons: List<DonInstanceId>,
    movements: List<CardMovement>,
  ) = PaymentReceipt(
    paymentIndex = prepared.index,
    kind = prepared.payment.kind,
    payer = prepared.payer,
    requestedQuantity = requested,
    paidQuantity = paid,
    selectedCards = cards,
    selectedDons = dons,
    movedCards = movements,
  )

  private fun createRequest(
    recipient: PlayerId,
    content: DecisionRequestContent,
    visibility: RequestVisibility,
    contextLabel: String,
  ): DecisionRequest? = decisionIdFactory?.invoke()?.let { id ->
    DecisionRequest(id, recipient, content, visibility, contextLabel)
  }

  private fun paymentStepId(index: Int) = "PAYMENT_$index"

  private fun copyFrame(
    source: PaymentFrame,
    state: GameState,
    context: EffectContext,
    activationAlreadyOccurred: Boolean,
    pending: PendingPaymentDecision? = source.pendingDecision,
    paymentIndex: Int = source.paymentIndex,
    acceptedOptionalPayments: Set<Int> = source.acceptedOptionalPayments,
    receipts: List<PaymentReceipt> = source.receipts,
    terminal: Boolean = source.terminal,
  ) = PaymentFrame(
    preparedPayments = source.preparedPayments,
    effectContext = context.copy(gameState = state),
    paymentIndex = paymentIndex,
    pendingDecision = pending,
    acceptedOptionalPayments = acceptedOptionalPayments,
    receipts = receipts,
    activationAlreadyOccurred = activationAlreadyOccurred,
    terminal = terminal,
  )

  private fun terminalImpossible(
    state: GameState,
    frame: PaymentFrame,
    reason: String,
    activationAlreadyOccurred: Boolean,
    events: List<GameEvent>,
  ): PaymentResult {
    val terminal = copyFrame(
      frame,
      state,
      frame.effectContext,
      activationAlreadyOccurred,
      pending = null,
      terminal = true,
    )
    return if (activationAlreadyOccurred) {
      PaymentResult.BecameImpossible(state, terminal, frame.paymentIndex, reason, events)
    } else {
      PaymentResult.ImpossibleBeforeActivation(state, terminal, frame.paymentIndex, reason, events)
    }
  }

  private companion object {
    val DON_MINUS_AREAS = setOf(
      GameArea.LEADER_AREA,
      GameArea.CHARACTER_AREA,
      GameArea.COST_AREA,
    )
    val RESTABLE_CARD_AREAS = setOf(
      GameArea.LEADER_AREA,
      GameArea.CHARACTER_AREA,
      GameArea.STAGE_AREA,
    )
    val SINGLE_CARD_SELECTION_PAYMENTS = setOf(
      PaymentKind.TRASH_HAND_CARD,
      PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND,
      PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK,
    )
    val SECRET_CARD_AREAS = setOf(
      GameArea.DECK,
      GameArea.HAND,
      GameArea.LIFE_AREA,
    )
    val CARD_AREAS = setOf(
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
