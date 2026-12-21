package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal fun validateEffect(effect: Effect, path: String, ctx: FclValidationContext) {
  validateEffectForm(effect, path, ctx)
  validateEffectCategory(effect, path, ctx)

  effect.activationConditions?.let {
    validateCondition(it, "$path.activation_conditions", ctx, ReferencePolicy(), null)
    if (containsEventActivatedBy(it) && !(effect.category == EffectCategory.AUTO &&
              effect.timing == AutoTiming.AFTER_EVENT_CARD_RESOLUTION)
    ) {
      ctx.semantic(
        CONDITION_EVENT_ACTIVATED_BY_OUT_OF_CONTEXT, "$path.activation_conditions",
        "EVENT_ACTIVATED_BY is only allowed in activation_conditions of AUTO with AFTER_EVENT_CARD_RESOLUTION"
      )
    }
  }

  effect.activationCosts?.forEachIndexed { i, p ->
    validatePayment(p, "$path.activation_costs[$i]", ctx, null)
  }

  effect.validWhen?.let {
    validateCondition(it, "$path.valid_when", ctx, ReferencePolicy(), null)
  }

  effect.continuous?.let { cont ->
    val policy = if (effect.category == EffectCategory.AUTO &&
      effect.timing == AutoTiming.ON_OPPONENT_CHARACTER_KO
    ) ReferencePolicy(allowEventObject = true, allowCandidate = true)
    else ReferencePolicy(allowCandidate = true)
    validateContinuous(cont, "$path.continuous", ctx, policy)
  }

  effect.replacement?.let { validateReplacement(it, "$path.replacement", ctx) }

  effect.resolution?.let { steps ->
    val basePolicy = if (effect.category == EffectCategory.AUTO &&
      effect.timing == AutoTiming.ON_OPPONENT_CHARACTER_KO
    ) ReferencePolicy(allowEventObject = true) else ReferencePolicy()
    validateStepRefsInTree(steps, "$path.resolution", ctx, StepTracker())
    validateResolutionSteps(steps, "$path.resolution", ctx, StepTracker(), basePolicy)
  }
}

private fun containsEventActivatedBy(cond: Condition): Boolean {
  if (cond.test == TestKind.EVENT_ACTIVATED_BY) return true
  cond.all?.forEach { if (containsEventActivatedBy(it)) return true }
  cond.any?.forEach { if (containsEventActivatedBy(it)) return true }
  cond.not?.let { if (containsEventActivatedBy(it)) return true }
  return false
}

private fun validateEffectForm(effect: Effect, path: String, ctx: FclValidationContext) {
  when (effect.category) {
    EffectCategory.AUTO -> {
      if (effect.timing == null) ctx.semantic(EFFECT_TIMING_REQUIRED, "$path.timing", "AUTO requires timing")
      if (effect.activationWindow != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.activation_window", "AUTO forbids activation_window")
      if (effect.effectForm == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.effect_form", "AUTO requires effect_form")
      if (effect.timing == AutoTiming.ON_OPPONENT_CHARACTER_KO) {
        ctx.requireMinVersion("1.6", "$path.timing", "ON_OPPONENT_CHARACTER_KO")
      }
    }
    EffectCategory.ACTIVATE -> {
      if (effect.activationWindow == null) ctx.semantic(EFFECT_ACTIVATION_WINDOW_REQUIRED, "$path.activation_window", "ACTIVATE requires activation_window")
      if (effect.timing != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.timing", "ACTIVATE forbids timing")
      if (effect.effectForm == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.effect_form", "ACTIVATE requires effect_form")
    }
    EffectCategory.PERMANENT -> {
      if (effect.effectForm != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.effect_form", "PERMANENT forbids effect_form")
      if (effect.resolution != null) ctx.semantic(EFFECT_PERMANENT_HAS_RESOLUTION, "$path.resolution", "PERMANENT must not have resolution")
      if (effect.continuous == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.continuous", "PERMANENT requires continuous")
    }
    EffectCategory.REPLACEMENT -> {
      if (effect.effectForm != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.effect_form", "REPLACEMENT forbids effect_form")
      if (effect.resolution != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.resolution", "REPLACEMENT forbids resolution")
      if (effect.continuous != null) ctx.semantic(EFFECT_REPLACEMENT_HAS_CONTINUOUS, "$path.continuous", "REPLACEMENT forbids continuous")
      if (effect.replacement == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.replacement", "REPLACEMENT requires replacement")
    }
  }
}

private fun validateEffectCategory(effect: Effect, path: String, ctx: FclValidationContext) {
  when (effect.effectForm) {
    EffectForm.ONE_SHOT -> {
      if (effect.resolution == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.resolution", "ONE_SHOT requires resolution")
      if (effect.continuous != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.continuous", "ONE_SHOT forbids continuous")
    }
    EffectForm.CONTINUOUS -> {
      if (effect.continuous == null) ctx.semantic(EFFECT_FORM_INVALID, "$path.continuous", "CONTINUOUS requires continuous")
      if (effect.resolution != null) ctx.semantic(EFFECT_FORM_INVALID, "$path.resolution", "CONTINUOUS forbids resolution")
      if (effect.category != EffectCategory.PERMANENT && effect.continuous?.duration == null) {
        ctx.semantic(EFFECT_CONTINUOUS_REQUIRES_DURATION, "$path.continuous.duration", "AUTO/ACTIVATE CONTINUOUS requires duration")
      }
    }
    null -> {}
  }
}

internal fun validateDuration(d: Duration, path: String, ctx: FclValidationContext) {
  when (d.kind) {
    DurationKind.UNTIL_START_OF_NEXT_TURN -> {
      if (d.player == null) ctx.semantic(DURATION_FIELD_MISSING, "$path.player", "UNTIL_START_OF_NEXT_TURN requires player")
      if (d.condition != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.condition", "UNTIL_START_OF_NEXT_TURN forbids condition")
    }
    DurationKind.UNTIL_END_OF_NEXT_TURN -> {
      ctx.requireMinVersion("1.8", path, "UNTIL_END_OF_NEXT_TURN")
      if (d.player == null) ctx.semantic(DURATION_FIELD_MISSING, "$path.player", "UNTIL_END_OF_NEXT_TURN requires player")
      if (d.condition != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.condition", "UNTIL_END_OF_NEXT_TURN forbids condition")
    }
    DurationKind.WHILE_VALID -> {
      if (d.condition == null) ctx.semantic(DURATION_FIELD_MISSING, "$path.condition", "WHILE_VALID requires condition")
      if (d.player != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.player", "WHILE_VALID forbids player")
    }
    DurationKind.PERMANENT -> {
      if (d.player != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.player", "PERMANENT forbids player")
      if (d.condition != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.condition", "PERMANENT forbids condition")
    }
    else -> {
      if (d.player != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.player", "${d.kind} forbids player")
      if (d.condition != null) ctx.semantic(DURATION_FIELD_FORBIDDEN, "$path.condition", "${d.kind} forbids condition")
    }
  }
}

internal fun validateContinuous(
  cont: ContinuousEffect, path: String, ctx: FclValidationContext, policy: ReferencePolicy,
) {
  val targets = listOfNotNull(cont.subject, cont.scope)
  if (targets.size != 1) ctx.semantic(CONTINUOUS_TARGET_INVALID, path, "continuous must have exactly one of subject/scope")

  cont.duration?.let { validateDuration(it, "$path.duration", ctx) }

  cont.scope?.let { scope ->
    if (scope.areas.isEmpty()) ctx.semantic(CONTINUOUS_TARGET_INVALID, "$path.scope.areas", "scope.areas must be non-empty")
    scope.areas.forEachIndexed { i, a -> validateReference(a, "$path.scope.areas[$i]", ctx, policy, null) }
    scope.player?.let { validateReference(it, "$path.scope.player", ctx, policy, null) }
    scope.filter?.let { validateCondition(it, "$path.scope.filter", ctx, policy.copy(allowCandidate = true), null) }
  }
  cont.subject?.let { validateReference(it, "$path.subject", ctx, policy, null) }
  cont.player?.let { validateReference(it, "$path.player", ctx, policy, null) }
  cont.attackerCondition?.let {
    validateCondition(it, "$path.attacker_condition", ctx, policy.copy(allowAttacker = true, allowCandidate = true), null)
  }
  cont.attackingPlayer?.let { validateReference(it, "$path.attacking_player", ctx, policy, null) }

  cont.targetScope?.let {
    if (it.areas.isEmpty()) ctx.semantic(CONTINUOUS_TARGET_INVALID, "$path.target_scope.areas", "target_scope.areas must be non-empty")
    it.filter?.let { f -> validateCondition(f, "$path.target_scope.filter", ctx, policy.copy(allowCandidate = true), null) }
  }
  cont.allowedTargets?.let {
    if (it.areas.isEmpty()) ctx.semantic(CONTINUOUS_TARGET_INVALID, "$path.allowed_targets.areas", "allowed_targets.areas must be non-empty")
    it.filter?.let { f -> validateCondition(f, "$path.allowed_targets.filter", ctx, policy.copy(allowCandidate = true), null) }
  }

  when (cont.kind) {
    ContinuousKind.GRANT_ATTACK_TARGET_PERMISSION -> {
      ctx.requireMinVersion("1.5", path, "GRANT_ATTACK_TARGET_PERMISSION")
      if (cont.targetScope == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.target_scope", "GRANT_ATTACK_TARGET_PERMISSION requires target_scope")
    }
    ContinuousKind.RESTRICT_ATTACK_TARGETS -> {
      ctx.requireMinVersion("1.5", path, "RESTRICT_ATTACK_TARGETS")
      if (cont.allowedTargets == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.allowed_targets", "RESTRICT_ATTACK_TARGETS requires allowed_targets")
      if (cont.player == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.player", "RESTRICT_ATTACK_TARGETS requires player")
    }
    ContinuousKind.PREVENT_ATTACK -> {
      ctx.requireMinVersion("1.8", path, "PREVENT_ATTACK")
      if (cont.duration == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.duration", "PREVENT_ATTACK requires duration")
    }
    ContinuousKind.PREVENT_BATTLE_KO -> {
      if (cont.attackerCondition == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.attacker_condition", "PREVENT_BATTLE_KO requires attacker_condition")
    }
    ContinuousKind.RESTRICT_KEYWORD_EFFECT_ACTIVATION -> {
      ctx.requireMinVersion("1.10", path, "RESTRICT_KEYWORD_EFFECT_ACTIVATION")
      if (cont.keywordEffect != KeywordEffectKind.BLOCKER) {
        ctx.semantic(CONTINUOUS_KEYWORD_RESTRICTION_INVALID, "$path.keyword_effect",
          "RESTRICT_KEYWORD_EFFECT_ACTIVATION only accepts BLOCKER in FCL 1.10.0")
      }
      if (cont.player == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.player", "RESTRICT_KEYWORD_EFFECT_ACTIVATION requires player")
    }
    ContinuousKind.GRANT_KEYWORD_EFFECT, ContinuousKind.REMOVE_KEYWORD_EFFECT -> {
      if (cont.keywordEffect == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.keyword_effect", "${cont.kind} requires keyword_effect")
    }
    ContinuousKind.MODIFY_CHARACTERISTIC -> {
      if (cont.property == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.property", "MODIFY_CHARACTERISTIC requires property")
      if (cont.operator == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.operator", "MODIFY_CHARACTERISTIC requires operator")
      else if (cont.property == CharacteristicProperty.NAME && cont.operator != ModifyOperator.SET) {
        ctx.semantic(CONTINUOUS_KIND_FIELD_FORBIDDEN, "$path.operator", "NAME only allows SET")
      }
    }
    ContinuousKind.MODIFY_POWER, ContinuousKind.MODIFY_COST -> {
      if (cont.operator == null || (cont.operator != ModifyOperator.ADD && cont.operator != ModifyOperator.SUBTRACT)) {
        ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.operator", "${cont.kind} requires ADD or SUBTRACT")
      }
    }
    ContinuousKind.SET_BASE_POWER, ContinuousKind.SET_BASE_COST -> {
      if (cont.value == null) ctx.semantic(CONTINUOUS_KIND_FIELD_MISSING, "$path.value", "${cont.kind} requires value")
    }
  }
}

private val REPLACEMENT_COMPATIBILITY: Map<ReplacementProcedure, Set<ReplacedPart>> = mapOf(
  ReplacementProcedure.ACTIVATION_COST_PAYMENT to setOf(ReplacedPart.ACTIVATION_COST_PAYMENT),
  ReplacementProcedure.LEADER_DAMAGE_PROCESSING to setOf(ReplacedPart.LEADER_DAMAGE, ReplacedPart.LIFE_TO_HAND_DURING_DAMAGE),
  ReplacementProcedure.CHARACTER_KO_PROCESSING to setOf(ReplacedPart.CHARACTER_KO),
  ReplacementProcedure.EFFECT_REMOVAL_FROM_FIELD to setOf(ReplacedPart.FIELD_REMOVAL_BY_EFFECT),
  ReplacementProcedure.ORDINARY_CARD_MOVEMENT to setOf(ReplacedPart.ORDINARY_CARD_MOVEMENT),
)

internal fun validateReplacement(rep: Replacement, path: String, ctx: FclValidationContext) {
  val allowed = REPLACEMENT_COMPATIBILITY[rep.target.procedure] ?: emptySet()
  if (rep.replacedPart !in allowed) {
    ctx.semantic(REPLACEMENT_MATRIX_INVALID, "$path.replaced_part",
      "replaced_part ${rep.replacedPart} is not compatible with procedure ${rep.target.procedure}")
  }
  if (rep.target.ruleRef.isBlank()) ctx.reference(UNKNOWN_RULE_REF, "$path.target.rule_ref", "rule_ref is required")
  validateReference(rep.target.subject, "$path.target.subject", ctx, ReferencePolicy(), null)
  rep.availableWhen?.let { validateCondition(it, "$path.available_when", ctx, ReferencePolicy(), null) }
  rep.duration?.let { validateDuration(it, "$path.duration", ctx) }
  rep.costs.forEachIndexed { i, p -> validatePayment(p, "$path.costs[$i]", ctx, null) }
  val procTracker = StepTracker()
  validateStepRefsInTree(rep.procedure, "$path.procedure", ctx, procTracker)
  validateResolutionSteps(rep.procedure, "$path.procedure", ctx, StepTracker(), ReferencePolicy())
}