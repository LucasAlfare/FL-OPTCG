package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal fun validateDocumentReferences(doc: CardDocument, ctx: FclValidationContext) {
  validateSourceReferenceIds(doc, ctx)
  validateAbilityIds(doc, ctx)
  validateAbilitySourceRefs(doc, ctx)
  validateBlockerSourceRefs(doc, ctx)
  validateEffectsAndSteps(doc, ctx)
}

private fun validateSourceReferenceIds(doc: CardDocument, ctx: FclValidationContext) {
  val seen = mutableSetOf<String>()
  doc.source.references.forEachIndexed { i, ref ->
    if (ref.id.isBlank()) {
      ctx.document(BLOCKER_REF_UNKNOWN, "source.references[$i].id", "reference id is required")
    } else if (!seen.add(ref.id)) {
      ctx.reference(DUPLICATE_SOURCE_REF_ID, "source.references[$i].id", "duplicate reference id '${ref.id}'")
    }
  }
}

private fun validateAbilityIds(doc: CardDocument, ctx: FclValidationContext) {
  val seen = mutableSetOf<String>()
  doc.abilities.forEachIndexed { i, ability ->
    if (!seen.add(ability.id)) {
      ctx.reference(DUPLICATE_ABILITY_ID, "abilities[$i].id", "duplicate ability id '${ability.id}'")
    }
    val effectIds = mutableSetOf<String>()
    ability.effects.forEachIndexed { j, effect ->
      if (!effectIds.add(effect.id)) {
        ctx.reference(DUPLICATE_EFFECT_ID, "abilities[$i].effects[$j].id", "duplicate effect id '${effect.id}'")
      }
    }
  }
}

private fun validateAbilitySourceRefs(doc: CardDocument, ctx: FclValidationContext) {
  val sourceIds = doc.source.references.map { it.id }.toSet()
  doc.abilities.forEachIndexed { i, ability ->
    ability.sourceRefs?.forEachIndexed { j, refId ->
      if (refId !in sourceIds) {
        ctx.reference(UNKNOWN_SOURCE_REF, "abilities[$i].source_refs[$j]", "source ref '$refId' not found in source.references")
      }
    }
  }
}

private fun validateBlockerSourceRefs(doc: CardDocument, ctx: FclValidationContext) {
  val sourceIds = doc.source.references.map { it.id }.toSet()
  doc.translation.blockers.forEachIndexed { i, blocker ->
    blocker.references?.forEachIndexed { j, refId ->
      if (refId !in sourceIds) {
        ctx.reference(UNKNOWN_SOURCE_REF, "translation.blockers[$i].references[$j]", "source ref '$refId' not found")
      }
    }
  }
}

private fun validateEffectsAndSteps(doc: CardDocument, ctx: FclValidationContext) {
  val sourceIds = doc.source.references.map { it.id }.toSet()
  doc.abilities.forEachIndexed { i, ability ->
    ability.effects.forEachIndexed { j, effect ->
      val path = "abilities[$i].effects[$j]"
      effect.replacement?.let { rep ->
        if (rep.target.ruleRef !in sourceIds) {
          ctx.reference(
            UNKNOWN_RULE_REF, "$path.replacement.target.rule_ref",
            "rule_ref '${rep.target.ruleRef}' not found in source.references"
          )
        }
      }
      effect.resolution?.let { steps ->
        validateStepRefsInTree(steps, "$path.resolution", ctx, StepTracker())
      }
    }
  }
}

internal fun validateStepRefsInTree(
  steps: List<ResolutionStep>, path: String, ctx: FclValidationContext, tracker: StepTracker,
) {
  steps.forEachIndexed { i, step ->
    val stepPath = "$path[$i]"
    validateStepReferences(step, stepPath, ctx, tracker)
    tracker.registerStep(step, ctx, stepPath)
    when (step.kind) {
      ResolutionStepKind.IF, ResolutionStepKind.THEN, ResolutionStepKind.IF_YOU_DO,
      ResolutionStepKind.OPTIONAL, ResolutionStepKind.REPEAT, ResolutionStepKind.SIMULTANEOUS -> {
        step.branch?.let { validateStepRefsInTree(it, "$stepPath.branch", ctx, tracker) }
        step.steps?.let { validateStepRefsInTree(it, "$stepPath.steps", ctx, tracker) }
      }
      ResolutionStepKind.CHOOSE_MODE -> {
        val snapshot = tracker.snapshot()
        val optionIds = mutableSetOf<String>()
        step.options?.forEachIndexed { oi, opt ->
          if (!optionIds.add(opt.id)) {
            ctx.reference(DUPLICATE_CHOOSE_MODE_OPTION_ID, "$stepPath.options[$oi].id", "duplicate option id '${opt.id}'")
          }
          tracker.restoreFromSnapshot(snapshot)
          validateStepRefsInTree(opt.steps, "$stepPath.options[$oi].steps", ctx, tracker)
        }
        tracker.restoreFromSnapshot(snapshot)
      }
      else -> {}
    }
  }
}

private fun validateStepReferences(
  step: ResolutionStep, path: String, ctx: FclValidationContext, tracker: StepTracker,
) {
  step.selection?.let {
    if (!tracker.hasSelect(it)) ctx.reference(UNKNOWN_SELECTION_REF, "$path.selection", "selection '$it' is not a prior SELECT")
  }
  step.subject?.id?.let {
    if (!tracker.hasSelect(it)) ctx.reference(UNKNOWN_SELECTION_REF, "$path.subject", "subject id '$it' is not a prior SELECT")
  }
  step.lookStep?.let {
    if (!tracker.hasLook(it)) ctx.reference(UNKNOWN_LOOK_REF, "$path.look_step", "look_step '$it' is not a prior LOOK")
  }
  step.dependsOn?.let {
    if (!tracker.hasPrior(it)) ctx.reference(UNKNOWN_DEPENDS_ON_REF, "$path.depends_on", "depends_on '$it' is not a prior step")
  }
  step.excluding?.forEachIndexed { i, exId ->
    if (!tracker.hasSelect(exId)) ctx.reference(UNKNOWN_EXCLUDING_REF, "$path.excluding[$i]", "excluding '$exId' is not a prior SELECT")
  }
}

internal class StepTracker {
  private val allIds = mutableSetOf<String>()
  private val visibleKinds = mutableMapOf<String, ResolutionStepKind>()
  private val visibleOperations = mutableMapOf<String, OperationKind>()

  fun registerStep(step: ResolutionStep, ctx: FclValidationContext, path: String) {
    if (!allIds.add(step.id)) {
      ctx.reference(DUPLICATE_STEP_ID, "$path.id", "duplicate step id '${step.id}'")
      return
    }
    visibleKinds[step.id] = step.kind
    step.operation?.let { visibleOperations[step.id] = it }
  }

  fun hasSelect(id: String) = visibleKinds[id] == ResolutionStepKind.SELECT
  fun hasLook(id: String) = visibleOperations[id] == OperationKind.LOOK
  fun hasReveal(id: String) = visibleOperations[id] == OperationKind.REVEAL
  fun hasPrior(id: String) = visibleKinds.containsKey(id)

  fun snapshot(): StepSnapshot = StepSnapshot(visibleKinds.toMap(), visibleOperations.toMap())
  fun restoreFromSnapshot(s: StepSnapshot) {
    visibleKinds.clear(); visibleKinds.putAll(s.kinds)
    visibleOperations.clear(); visibleOperations.putAll(s.operations)
  }
}

internal data class StepSnapshot(
  val kinds: Map<String, ResolutionStepKind>,
  val operations: Map<String, OperationKind>,
)