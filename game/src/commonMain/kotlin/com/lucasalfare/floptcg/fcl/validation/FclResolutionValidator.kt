package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal fun validateResolutionSteps(
  steps: List<ResolutionStep>, path: String, ctx: FclValidationContext,
  tracker: StepTracker, policy: ReferencePolicy,
) {
  steps.forEachIndexed { i, step ->
    validateStepSemantics(step, "$path[$i]", ctx, tracker, policy)
    tracker.registerStep(step, ctx, "$path[$i]")
    when (step.kind) {
      ResolutionStepKind.IF, ResolutionStepKind.THEN, ResolutionStepKind.IF_YOU_DO,
      ResolutionStepKind.OPTIONAL, ResolutionStepKind.REPEAT -> {
        step.branch?.let { validateResolutionSteps(it, "$path[$i].branch", ctx, tracker, policy) }
        step.steps?.let { validateResolutionSteps(it, "$path[$i].steps", ctx, tracker, policy) }
      }
      ResolutionStepKind.SIMULTANEOUS -> {
        step.steps?.let { validateResolutionSteps(it, "$path[$i].steps", ctx, tracker, policy) }
      }
      ResolutionStepKind.CHOOSE_MODE -> {
        step.options?.forEachIndexed { oi, opt ->
          validateResolutionSteps(opt.steps, "$path[$i].options[$oi].steps", ctx, tracker, policy)
        }
      }
      else -> {}
    }
  }
}

internal fun validateStepSemantics(
  step: ResolutionStep, path: String, ctx: FclValidationContext,
  tracker: StepTracker, policy: ReferencePolicy,
) {
  step.condition?.let {
    validateCondition(it, "$path.condition", ctx, policy, tracker)
  }
  step.filter?.let {
    validateCondition(it, "$path.filter", ctx, policy.copy(allowCandidate = true), tracker)
  }
  step.subject?.let { s ->
    s.reference?.let { validateReference(it, "$path.subject", ctx, policy, tracker) }
  }
  step.recipient?.let { validateReference(it, "$path.recipient", ctx, policy, tracker) }
  step.player?.let { validateReference(it, "$path.player", ctx, policy, tracker) }
  step.sourceArea?.let { validateReference(it, "$path.source_area", ctx, policy, tracker) }
  step.destinationArea?.let { validateReference(it, "$path.destination_area", ctx, policy, tracker) }
  step.area?.let { validateReference(it, "$path.area", ctx, policy, tracker) }
  step.areas?.forEachIndexed { i, a -> validateReference(a, "$path.areas[$i]", ctx, policy, tracker) }
  step.chooser?.let { validateReference(it, "$path.chooser", ctx, policy, tracker) }
  step.orderChooser?.let { validateReference(it, "$path.order_chooser", ctx, policy, tracker) }
  step.value?.let { validateValue(it, "$path.value", ctx, tracker) }
  step.recipients?.forEachIndexed { i, r -> validateReference(r, "$path.recipients[$i]", ctx, policy, tracker) }
  step.duration?.let { validateDuration(it, "$path.duration", ctx) }
  step.quantity?.let { q ->
    validateQuantity(q, "$path.quantity", ctx, tracker, allowAll = step.kind == ResolutionStepKind.SELECT)
  }

  when (step.kind) {
    ResolutionStepKind.SELECT -> validateSelect(step, path, ctx, tracker, policy)
    ResolutionStepKind.REMAINDER -> validateRemainder(step, path, ctx, tracker)
    ResolutionStepKind.OPERATION -> validateOperation(step, path, ctx, tracker)
    ResolutionStepKind.IF -> if (step.condition == null || step.branch == null) {
      ctx.semantic(STEP_FIELD_MISSING, path, "IF requires condition and branch")
    }
    ResolutionStepKind.THEN -> if (step.branch == null && step.steps == null) {
      ctx.semantic(STEP_FIELD_MISSING, path, "THEN requires branch or steps")
    }
    ResolutionStepKind.IF_YOU_DO -> {
      if (step.dependsOn == null) ctx.semantic(STEP_FIELD_MISSING, "$path.depends_on", "IF_YOU_DO requires depends_on")
      if (step.branch == null && step.steps == null) ctx.semantic(STEP_FIELD_MISSING, path, "IF_YOU_DO requires branch or steps")
    }
    ResolutionStepKind.OPTIONAL -> {
      if (step.chooser == null) ctx.semantic(STEP_FIELD_MISSING, "$path.chooser", "OPTIONAL requires chooser")
      if (step.branch == null && step.steps == null) ctx.semantic(STEP_FIELD_MISSING, path, "OPTIONAL requires branch or steps")
    }
    ResolutionStepKind.CHOOSE_MODE -> {
      if (step.options.isNullOrEmpty()) ctx.semantic(STEP_CHOOSE_MODE_EMPTY, "$path.options", "CHOOSE_MODE requires non-empty options")
      if (step.chooser == null) ctx.semantic(STEP_FIELD_MISSING, "$path.chooser", "CHOOSE_MODE requires chooser")
    }
    ResolutionStepKind.SIMULTANEOUS -> if (step.steps.isNullOrEmpty()) {
      ctx.semantic(STEP_FIELD_MISSING, "$path.steps", "SIMULTANEOUS requires non-empty steps")
    }
    ResolutionStepKind.REPEAT -> {
      if (step.quantity == null) ctx.semantic(STEP_FIELD_MISSING, "$path.quantity", "REPEAT requires quantity")
      if (step.steps.isNullOrEmpty()) ctx.semantic(STEP_FIELD_MISSING, "$path.steps", "REPEAT requires non-empty steps")
    }
  }
}

private fun validateSelect(
  step: ResolutionStep, path: String, ctx: FclValidationContext,
  tracker: StepTracker, policy: ReferencePolicy,
) {
  if (step.objectKind == null) ctx.semantic(STEP_FIELD_MISSING, "$path.object", "SELECT requires object")
  if (step.areas.isNullOrEmpty()) ctx.semantic(STEP_FIELD_MISSING, "$path.areas", "SELECT requires non-empty areas")
  if (step.quantity == null) ctx.semantic(STEP_FIELD_MISSING, "$path.quantity", "SELECT requires quantity")
  if (step.information == null) ctx.semantic(STEP_FIELD_MISSING, "$path.information", "SELECT requires information")
  val qMode = step.quantity?.mode
  if (qMode == QuantityKind.ALL) {
    if (step.chooser != null) ctx.semantic(STEP_FIELD_FORBIDDEN, "$path.chooser", "ALL forbids chooser")
  } else if (step.chooser == null) {
    ctx.semantic(STEP_FIELD_MISSING, "$path.chooser", "SELECT requires chooser (except ALL)")
  }
  if (step.information == Information.LOOKED_BY_CHOOSER || step.information == Information.REVEALED_TO_CHOOSER) {
    if (step.informationStep == null) {
      ctx.semantic(STEP_FIELD_MISSING, "$path.information_step", "${step.information} requires information_step")
    }
  }
}

private fun validateRemainder(step: ResolutionStep, path: String, ctx: FclValidationContext, tracker: StepTracker) {
  if (step.lookStep == null) {
    ctx.semantic(STEP_FIELD_MISSING, "$path.look_step", "REMAINDER requires look_step")
  }
}

private fun validateOperation(step: ResolutionStep, path: String, ctx: FclValidationContext, tracker: StepTracker) {
  val op = step.operation ?: run {
    ctx.semantic(STEP_FIELD_MISSING, "$path.operation", "OPERATION requires operation")
    return
  }
  val present = mutableSetOf<String>()
  if (step.subject != null) present += "subject"
  if (step.recipient != null) present += "recipient"
  if (step.player != null) present += "player"
  if (step.selection != null) present += "selection"
  if (step.sourceArea != null) present += "source_area"
  if (step.destinationArea != null) present += "destination_area"
  if (step.face != null) present += "face"
  if (step.state != null) present += "state"
  if (step.position != null) present += "position"
  if (step.sourceState != null) present += "source_state"
  if (step.arrivalState != null) present += "arrival_state"
  if (step.recipients != null) present += "recipients"
  if (step.area != null) present += "area"
  if (step.operator != null) present += "operator"
  if (step.value != null) present += "value"
  if (step.duration != null) present += "duration"
  if (step.property != null) present += "property"
  if (step.keywordEffect != null) present += "keyword_effect"
  if (step.outcome != null) present += "outcome"
  if (step.lookStep != null) present += "look_step"
  if (step.orderChooser != null) present += "order_chooser"
  if (step.quantity != null) present += "quantity"

  val required: Set<String>
  val allowed: Set<String>
  when (op) {
    OperationKind.DRAW -> { required = setOf("player", "quantity"); allowed = setOf("player", "quantity") }
    OperationKind.TRASH_HAND, OperationKind.TRASH_DECK -> { required = setOf("player", "selection"); allowed = setOf("player", "selection") }
    OperationKind.KO_CHARACTER -> { required = setOf(); allowed = setOf("subject", "selection") }
    OperationKind.MOVE_CARD -> { required = setOf("source_area", "destination_area"); allowed = setOf("subject", "selection", "source_area", "destination_area", "face", "state", "position", "order_chooser") }
    OperationKind.REST, OperationKind.SET_ACTIVE -> { required = setOf(); allowed = setOf("subject", "selection") }
    OperationKind.GIVE_DON -> { required = setOf("recipient", "quantity", "source_state"); allowed = setOf("recipient", "quantity", "source_state") }
    OperationKind.ADD_DON -> { required = setOf("player", "quantity", "arrival_state"); allowed = setOf("player", "quantity", "arrival_state") }
    OperationKind.DON_MINUS -> { required = setOf("player", "quantity"); allowed = setOf("player", "quantity") }
    OperationKind.PLAY_CARD -> { required = setOf("source_area", "player"); allowed = setOf("subject", "selection", "source_area", "player", "state") }
    OperationKind.REVEAL -> { required = setOf(); allowed = setOf("subject", "selection", "look_step", "recipients") }
    OperationKind.LOOK -> { required = setOf("area", "player", "quantity"); allowed = setOf("area", "player", "quantity") }
    OperationKind.SHUFFLE_DECK -> { required = setOf("player"); allowed = setOf("player") }
    OperationKind.MODIFY_POWER, OperationKind.MODIFY_COST -> { required = setOf("operator", "value", "duration"); allowed = setOf("subject", "selection", "operator", "value", "duration") }
    OperationKind.SET_BASE_POWER, OperationKind.SET_BASE_COST -> { required = setOf("value", "duration"); allowed = setOf("subject", "selection", "value", "duration") }
    OperationKind.MODIFY_CHARACTERISTIC -> { required = setOf("property", "operator", "value", "duration"); allowed = setOf("subject", "selection", "property", "operator", "value", "duration") }
    OperationKind.GRANT_KEYWORD_EFFECT -> { required = setOf("keyword_effect", "duration"); allowed = setOf("subject", "selection", "keyword_effect", "duration") }
    OperationKind.DEAL_LEADER_DAMAGE -> { required = setOf("player", "quantity"); allowed = setOf("player", "quantity") }
    OperationKind.MOVE_LIFE_CARD -> { required = setOf("source_area", "destination_area"); allowed = setOf("subject", "selection", "source_area", "destination_area", "position", "face", "order_chooser") }
    OperationKind.POSITION_CARD -> { required = setOf("destination_area", "position"); allowed = setOf("subject", "selection", "destination_area", "position", "order_chooser") }
    OperationKind.RETURN_CARD -> { required = setOf("destination_area"); allowed = setOf("subject", "selection", "destination_area", "position") }
    OperationKind.END_GAME -> { required = setOf("player", "outcome"); allowed = setOf("player", "outcome") }
    OperationKind.PREVENT_ATTACK -> { required = setOf("duration"); allowed = setOf("subject", "selection", "duration") }
  }

  val extra = present - allowed
  if (extra.isNotEmpty()) {
    ctx.semantic(OPERATION_PARAM_FORBIDDEN, path, "operation ${op.name} forbids fields: $extra")
  }
  val missing = required - present
  if (missing.isNotEmpty()) {
    ctx.semantic(OPERATION_PARAM_MISSING, path, "operation ${op.name} requires fields: $missing")
  }
  if (op in setOf(OperationKind.KO_CHARACTER, OperationKind.REST, OperationKind.SET_ACTIVE) &&
    (step.subject != null) == (step.selection != null)
  ) {
    ctx.semantic(OPERATION_SUBJECT_SELECTION_NOT_EXACT_ONE, path, "must have exactly one of subject/selection")
  }
  if (op == OperationKind.REVEAL) {
    val count = listOfNotNull(step.subject, step.selection, step.lookStep).size
    if (count != 1) ctx.semantic(OPERATION_SUBJECT_SELECTION_NOT_EXACT_ONE, path,
      "REVEAL requires exactly one of subject/selection/look_step")
    step.lookStep?.let { ctx.requireMinVersion("1.7", "$path.look_step", "look_step on REVEAL") }
  }
}

internal fun validatePayment(payment: Payment, path: String, ctx: FclValidationContext, tracker: StepTracker?) {
  payment.quantity?.let {
    validateQuantity(it, "$path.quantity", ctx, tracker, allowAll = false)
    if (it.mode == QuantityKind.ALL) ctx.semantic(QUANTITY_ALL_NOT_ALLOWED, "$path.quantity", "ALL forbidden in payment")
  }
  payment.selection?.let {
    validateSelection(it, "$path.selection", ctx, tracker)
    if (it.quantity?.mode == QuantityKind.ALL) {
      ctx.semantic(QUANTITY_ALL_NOT_ALLOWED, "$path.selection.quantity", "ALL forbidden in payment")
    }
  }
  payment.subject?.let { validateReference(it, "$path.subject", ctx, ReferencePolicy(), tracker) }
  payment.payer?.let {
    if (it.kind != ReferenceForm.PLAYER) ctx.semantic(REFERENCE_FORM_INVALID, "$path.payer", "payer must be PLAYER reference")
    validateReference(it, "$path.payer", ctx, ReferencePolicy(), tracker)
  }
  when (payment.kind) {
    PaymentKind.REST_DON, PaymentKind.DON_MINUS -> {
      if (payment.quantity == null && payment.selection == null) {
        ctx.semantic(PAYMENT_KIND_FIELD_MISSING, path, "${payment.kind} requires quantity or selection")
      }
      payment.quantity?.let {
        if (it.mode != QuantityKind.FIXED) ctx.semantic(QUANTITY_MODE_INVALID, "$path.quantity", "${payment.kind} requires FIXED")
      }
      payment.selection?.let { sel ->
        if (sel.quantity?.mode != QuantityKind.FIXED) {
          ctx.semantic(QUANTITY_MODE_INVALID, "$path.selection.quantity", "${payment.kind} selection requires FIXED")
        }
      }
    }
    PaymentKind.REST_CARD -> {
      val hasSubject = payment.subject != null
      val hasSelection = payment.selection != null
      if (hasSubject && hasSelection) {
        ctx.semantic(PAYMENT_KIND_FIELD_MISSING, path, "REST_CARD accepts subject OR selection, not both")
      }
      if (hasSubject) {
        if (payment.subject?.kind != ReferenceForm.SOURCE) {
          ctx.semantic(PAYMENT_SELECTION_INVALID, "$path.subject", "REST_CARD subject must be SOURCE")
        }
      } else if (hasSelection) {
        ctx.requireMinVersion("1.5", "$path.selection", "REST_CARD multiple selection")
        val qMode = payment.selection?.quantity?.mode
        if (qMode != QuantityKind.FIXED) {
          ctx.semantic(PAYMENT_REST_CARD_NOT_FIXED, "$path.selection.quantity",
            "REST_CARD selection quantity must be FIXED, got $qMode")
        }
      } else {
        ctx.semantic(PAYMENT_KIND_FIELD_MISSING, path, "REST_CARD requires subject or selection")
      }
    }
    PaymentKind.TRASH_HAND_CARD, PaymentKind.PLACE_HAND_CARD_BOTTOM_DECK -> {
      if (payment.quantity != null) {
        if (payment.quantity.mode != QuantityKind.FIXED) {
          ctx.semantic(QUANTITY_MODE_INVALID, "$path.quantity", "${payment.kind} requires FIXED")
        }
      }
    }
    PaymentKind.RETURN_CHARACTER_TO_OWNER_HAND -> {
      ctx.requireMinVersion("1.4", path, "RETURN_CHARACTER_TO_OWNER_HAND")
      if (payment.quantity != null && payment.quantity.mode != QuantityKind.FIXED) {
        ctx.semantic(QUANTITY_MODE_INVALID, "$path.quantity", "${payment.kind} requires FIXED")
      }
    }
    PaymentKind.ADD_LIFE_TO_HAND -> {
      if (payment.quantity == null && payment.selection == null) {
        ctx.semantic(PAYMENT_KIND_FIELD_MISSING, path, "ADD_LIFE_TO_HAND requires quantity or selection")
      }
    }
  }
}