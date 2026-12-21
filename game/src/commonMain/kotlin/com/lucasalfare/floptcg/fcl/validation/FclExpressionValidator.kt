package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal data class ReferencePolicy(
  val allowCandidate: Boolean = false,
  val allowAttacker: Boolean = false,
  val allowEventObject: Boolean = false,
)

internal fun validateCondition(
  cond: Condition, path: String, ctx: FclValidationContext,
  policy: ReferencePolicy, tracker: StepTracker?,
) {
  val forms = listOfNotNull(cond.all, cond.any, cond.not, cond.test)
  if (forms.size != 1) {
    ctx.semantic(CONDITION_FORM_INVALID, path, "condition must have exactly one of all/any/not/test")
    return
  }
  cond.all?.let {
    if (it.isEmpty()) ctx.semantic(CONDITION_ALL_EMPTY, "$path.all", "all must be non-empty")
    it.forEachIndexed { i, c -> validateCondition(c, "$path.all[$i]", ctx, policy, tracker) }
  }
  cond.any?.let {
    if (it.isEmpty()) ctx.semantic(CONDITION_ANY_EMPTY, "$path.any", "any must be non-empty")
    it.forEachIndexed { i, c -> validateCondition(c, "$path.any[$i]", ctx, policy, tracker) }
  }
  cond.not?.let { validateCondition(it, "$path.not", ctx, policy, tracker) }
  cond.test?.let { test -> validateTest(cond, test, path, ctx, policy, tracker) }
  cond.filter?.let {
    validateCondition(it, "$path.filter", ctx, policy.copy(allowCandidate = true), tracker)
  }
}

private fun validateTest(
  cond: Condition, test: TestKind, path: String, ctx: FclValidationContext,
  policy: ReferencePolicy, tracker: StepTracker?,
) {
  checkTestRelevantFields(cond, test, path, ctx)
  when (test) {
    TestKind.PROPERTY_COMPARE -> validatePropertyCompare(cond, path, ctx)
    TestKind.COLOR_SET_COMPARE -> validateColorSetCompare(cond, path, ctx)
    TestKind.INSTANCE_IDENTITY_COMPARE -> validateInstanceIdentity(cond, path, ctx)
    TestKind.EVENT_ACTIVATED_BY -> validateEventActivatedBy(path, ctx)
    else -> {}
  }
  cond.subject?.let { validateReference(it, "$path.subject", ctx, policy, tracker) }
  cond.player?.let { validateReference(it, "$path.player", ctx, policy, tracker) }
  cond.subjectA?.let { validateReference(it, "$path.subject_a", ctx, policy, tracker) }
  cond.subjectB?.let { validateReference(it, "$path.subject_b", ctx, policy, tracker) }
  cond.otherSubject?.let { validateReference(it, "$path.other_subject", ctx, policy, tracker) }
  cond.value?.let { validateValue(it, "$path.value", ctx, tracker) }
  cond.areas?.forEachIndexed { i, a -> validateReference(a, "$path.areas[$i]", ctx, policy, tracker) }
}

private val TEST_RELEVANT_FIELDS: Map<TestKind, Set<String>> = mapOf(
  TestKind.PROPERTY_COMPARE to setOf("subject", "property", "operator", "value", "minimum", "maximum", "filter"),
  TestKind.COLOR_SET_COMPARE to setOf("subject_a", "subject_b", "relation", "colors", "filter"),
  TestKind.INSTANCE_IDENTITY_COMPARE to setOf("subject_a", "subject_b", "relation", "filter"),
)

private fun checkTestRelevantFields(
  cond: Condition, test: TestKind, path: String, ctx: FclValidationContext,
) {
  val allowed = TEST_RELEVANT_FIELDS[test] ?: return
  val present = mutableSetOf<String>()
  if (cond.subject != null) present += "subject"
  if (cond.property != null) present += "property"
  if (cond.operator != null) present += "operator"
  if (cond.value != null) present += "value"
  if (cond.minimum != null) present += "minimum"
  if (cond.maximum != null) present += "maximum"
  if (cond.player != null) present += "player"
  if (cond.area != null) present += "area"
  if (cond.objectKind != null) present += "object"
  if (cond.areas != null) present += "areas"
  if (cond.filter != null) present += "filter"
  if (cond.relation != null) present += "relation"
  if (cond.colors != null) present += "colors"
  if (cond.subjectA != null) present += "subject_a"
  if (cond.subjectB != null) present += "subject_b"
  if (cond.otherSubject != null) present += "other_subject"
  val extra = present - allowed
  if (extra.isNotEmpty()) {
    ctx.semantic(OPERATION_PARAM_FORBIDDEN, path, "test ${test.name} forbids fields: $extra")
  }
}

private fun validatePropertyCompare(
  cond: Condition, path: String, ctx: FclValidationContext,
) {
  if (cond.property == null) ctx.semantic(OPERATION_PARAM_MISSING, path, "PROPERTY_COMPARE requires property")
  if (cond.operator == null) ctx.semantic(OPERATION_PARAM_MISSING, path, "PROPERTY_COMPARE requires operator")
  val op = cond.operator
  if (op == CompareOperator.INCLUSIVE_RANGE) {
    if (cond.minimum == null || cond.maximum == null) {
      ctx.semantic(CONDITION_INCLUSIVE_RANGE_INVALID, path, "INCLUSIVE_RANGE requires minimum and maximum")
    }
    if (cond.value != null) {
      ctx.semantic(CONDITION_INCLUSIVE_RANGE_INVALID, path, "INCLUSIVE_RANGE forbids value")
    }
  } else if (op != null) {
    if (cond.value == null) ctx.semantic(OPERATION_PARAM_MISSING, path, "operator ${op.name} requires value")
    if (cond.minimum != null || cond.maximum != null) {
      ctx.semantic(OPERATION_PARAM_FORBIDDEN, path, "operator ${op.name} forbids minimum/maximum")
    }
    if (op == CompareOperator.EQ && cond.property in setOf(PropertyName.COLOR, PropertyName.TYPE, PropertyName.NAME)) {
      val lit = cond.value?.literal
      if (lit != null && lit !is LiteralValue.Str) {
        ctx.semantic(CONDITION_PROPERTY_VALUE_INVALID, "$path.value", "${cond.property} EQ requires string literal")
      }
    }
  }
}

private fun validateColorSetCompare(cond: Condition, path: String, ctx: FclValidationContext) {
  if (cond.colors.isNullOrEmpty()) ctx.semantic(CONDITION_COLOR_SET_INVALID, "$path.colors", "colors must be non-empty")
  if (cond.subjectA == null) ctx.semantic(CONDITION_COLOR_SET_INVALID, "$path.subject_a", "subject_a is required")
  if (cond.subjectB == null) ctx.semantic(CONDITION_COLOR_SET_INVALID, "$path.subject_b", "subject_b is required")
  if (cond.relation !in setOf("DISJOINT", "OVERLAPS", "EQUAL")) {
    ctx.semantic(CONDITION_COLOR_SET_INVALID, "$path.relation", "relation must be DISJOINT/OVERLAPS/EQUAL, got '${cond.relation}'")
  }
}

private fun validateInstanceIdentity(cond: Condition, path: String, ctx: FclValidationContext) {
  ctx.requireMinVersion("1.9", path, "INSTANCE_IDENTITY_COMPARE")
  if (cond.subjectA == null) ctx.semantic(CONDITION_INSTANCE_IDENTITY_INVALID, "$path.subject_a", "subject_a is required")
  if (cond.subjectB == null) ctx.semantic(CONDITION_INSTANCE_IDENTITY_INVALID, "$path.subject_b", "subject_b is required")
  if (cond.relation !in setOf("SAME", "DIFFERENT")) {
    ctx.semantic(CONDITION_INSTANCE_IDENTITY_INVALID, "$path.relation", "relation must be SAME/DIFFERENT, got '${cond.relation}'")
  }
}

private fun validateEventActivatedBy(path: String, ctx: FclValidationContext) {
  ctx.semantic(
    CONDITION_EVENT_ACTIVATED_BY_OUT_OF_CONTEXT, path,
    "EVENT_ACTIVATED_BY is only valid in activation_conditions of AUTO with AFTER_EVENT_CARD_RESOLUTION"
  )
}

internal fun validateValue(value: Value, path: String, ctx: FclValidationContext, tracker: StepTracker?) {
  val forms = listOfNotNull(
    value.literal, value.property, value.countArea, value.countObjects, value.countSelection,
    value.donCount, value.donGiven, value.sumCost, value.countGroups, value.scale
  )
  if (forms.size != 1) {
    ctx.semantic(VALUE_FORM_INVALID, path, "value must have exactly one form")
    return
  }
  value.countGroups?.let {
    if (it.groupSize <= 0) ctx.semantic(COUNT_GROUPS_DIVISOR_INVALID, "$path.count_groups.group_size", "group_size must be positive")
    ctx.requireMinVersion("1.8", "$path.count_groups", "count_groups")
    validateCountSource(it.countSource, "$path.count_groups.count_source", ctx, tracker)
  }
  value.scale?.let {
    if (it.multiplier <= 0) ctx.semantic(SCALE_MULTIPLIER_INVALID, "$path.scale.multiplier", "multiplier must be positive")
    ctx.requireMinVersion("1.7", "$path.scale", "scale")
    validateCountSource(it.countSource, "$path.scale.count_source", ctx, tracker)
  }
  value.countSelection?.let {
    if (tracker == null || !tracker.hasSelect(it.selection)) {
      ctx.reference(UNKNOWN_SELECTION_REF, "$path.count_selection.selection", "count_selection '${it.selection}' is not a prior SELECT")
    }
  }
}

internal fun validateCountSource(cs: CountSource, path: String, ctx: FclValidationContext, tracker: StepTracker?) {
  val forms = listOfNotNull(cs.countArea, cs.countObjects, cs.countSelection, cs.donCount, cs.donGiven)
  if (forms.size != 1) {
    ctx.semantic(COUNT_SOURCE_FORM_INVALID, path, "count_source must have exactly one form")
    return
  }
  cs.countSelection?.let {
    if (tracker == null || !tracker.hasSelect(it.selection)) {
      ctx.reference(UNKNOWN_SELECTION_REF, "$path.count_selection.selection", "count_selection '${it.selection}' is not a prior SELECT")
    }
  }
}

internal fun validateQuantity(
  q: Quantity, path: String, ctx: FclValidationContext, tracker: StepTracker?, allowAll: Boolean,
) {
  when (q.mode) {
    QuantityKind.FIXED -> {
      if (q.value == null) ctx.semantic(QUANTITY_FIXED_INVALID, "$path.value", "FIXED requires value")
      if (q.maximum != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.maximum", "FIXED forbids maximum")
      if (q.dynamic != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.dynamic", "FIXED forbids dynamic")
      q.value?.let { validateValue(it, "$path.value", ctx, tracker) }
    }
    QuantityKind.UP_TO -> {
      if (q.maximum == null) ctx.semantic(QUANTITY_UP_TO_INVALID, "$path.maximum", "UP_TO requires maximum")
      if (q.value != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.value", "UP_TO forbids value")
      if (q.dynamic != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.dynamic", "UP_TO forbids dynamic")
      q.maximum?.let { validateValue(it, "$path.maximum", ctx, tracker) }
    }
    QuantityKind.DYNAMIC -> {
      if (q.dynamic == null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.dynamic", "DYNAMIC requires dynamic")
      if (q.value != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.value", "DYNAMIC forbids value")
      if (q.maximum != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.maximum", "DYNAMIC forbids maximum")
      q.dynamic?.let { validateValue(it, "$path.dynamic", ctx, tracker) }
    }
    QuantityKind.ALL -> {
      ctx.requireMinVersion("1.9", path, "ALL quantity")
      if (!allowAll) ctx.semantic(QUANTITY_ALL_NOT_ALLOWED, path, "ALL is only allowed for SELECT")
      if (q.value != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.value", "ALL forbids value")
      if (q.maximum != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.maximum", "ALL forbids maximum")
      if (q.dynamic != null) ctx.semantic(QUANTITY_MODE_INVALID, "$path.dynamic", "ALL forbids dynamic")
    }
  }
}

internal fun validateReference(
  ref: Reference, path: String, ctx: FclValidationContext,
  policy: ReferencePolicy, tracker: StepTracker?,
) {
  when (ref.kind) {
    ReferenceForm.SOURCE, ReferenceForm.BATTLE, ReferenceForm.ATTACK_TARGET -> {}
    ReferenceForm.EVENT_OBJECT -> if (!policy.allowEventObject) {
      ctx.semantic(REFERENCE_EVENT_OBJECT_OUT_OF_CONTEXT, path,
        "EVENT_OBJECT is only valid inside ON_OPPONENT_CHARACTER_KO effect")
    }
    ReferenceForm.ATTACKER -> if (!policy.allowAttacker) {
      ctx.semantic(REFERENCE_ATTACKER_OUT_OF_CONTEXT, path,
        "ATTACKER is only valid inside PREVENT_BATTLE_KO.attacker_condition")
    }
    ReferenceForm.CANDIDATE -> if (!policy.allowCandidate) {
      ctx.semantic(REFERENCE_CANDIDATE_OUT_OF_CONTEXT, path, "CANDIDATE is only valid inside filters")
    }
    ReferenceForm.PLAYER -> if (ref.role == null) {
      ctx.semantic(REFERENCE_FORM_INVALID, path, "PLAYER reference requires role")
    }
    ReferenceForm.AREA -> {
      if (ref.player == null) ctx.semantic(REFERENCE_FORM_INVALID, "$path.player", "AREA requires player")
      else validateReference(ref.player, "$path.player", ctx, policy, tracker)
      if (ref.areaName == null) ctx.semantic(REFERENCE_FORM_INVALID, "$path.name", "AREA requires name")
    }
    ReferenceForm.SELECTED_OBJECT, ReferenceForm.SELECTED_SET -> {
      val sel = ref.selection
      if (sel == null) ctx.semantic(REFERENCE_FORM_INVALID, "$path.selection", "${ref.kind} requires selection")
      else if (tracker == null || !tracker.hasSelect(sel)) {
        ctx.reference(UNKNOWN_SELECTION_REF, "$path.selection", "selection '$sel' is not a prior SELECT")
      }
    }
    ReferenceForm.TEXT_DESIGNATED_OBJECT -> if (ref.designation == null) {
      ctx.semantic(REFERENCE_FORM_INVALID, "$path.designation", "TEXT_DESIGNATED_OBJECT requires designation")
    }
    ReferenceForm.TOP_CARD -> {
      if (ref.player == null) ctx.semantic(REFERENCE_FORM_INVALID, "$path.player", "TOP_CARD requires player")
      else validateReference(ref.player, "$path.player", ctx, policy, tracker)
      if (ref.area == null) {
        ctx.semantic(REFERENCE_FORM_INVALID, "$path.area", "TOP_CARD requires area")
      } else {
        validateReference(ref.area, "$path.area", ctx, policy, tracker)
      }
    }
  }
}

internal fun validateSelection(sel: Selection, path: String, ctx: FclValidationContext, tracker: StepTracker?) {
  sel.filter?.let { validateCondition(it, "$path.filter", ctx, ReferencePolicy(allowCandidate = true), tracker) }
  sel.areas?.forEachIndexed { i, a -> validateReference(a, "$path.areas[$i]", ctx, ReferencePolicy(), tracker) }
  sel.chooser?.let {
    if (it.kind != ReferenceForm.PLAYER) ctx.semantic(REFERENCE_FORM_INVALID, "$path.chooser", "chooser must be a PLAYER reference")
    validateReference(it, "$path.chooser", ctx, ReferencePolicy(), tracker)
  }
  sel.orderChooser?.let {
    if (it.kind != ReferenceForm.PLAYER) ctx.semantic(REFERENCE_FORM_INVALID, "$path.order_chooser", "order_chooser must be a PLAYER reference")
    validateReference(it, "$path.order_chooser", ctx, ReferencePolicy(), tracker)
  }
  sel.quantity?.let { validateQuantity(it, "$path.quantity", ctx, tracker, allowAll = true) }
}