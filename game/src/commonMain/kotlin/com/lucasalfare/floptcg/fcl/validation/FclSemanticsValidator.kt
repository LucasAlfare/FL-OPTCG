package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal fun validateDocumentSemantics(doc: CardDocument, ctx: FclValidationContext) {
  doc.abilities.forEachIndexed { i, ability -> validateAbilitySemantics(ability, i, ctx) }
}

private fun validateAbilitySemantics(ability: Ability, index: Int, ctx: FclValidationContext) {
  val path = "abilities[$index]"
  ability.additionalNames?.let {
    if (it.isNotEmpty()) ctx.requireMinVersion("1.10", "$path.additional_names", "additional_names")
  }
  ability.eventActivation?.let { act ->
    if (act.window == EventActivationWindow.TRIGGER) {
      val hasAutoTrigger = ability.effects.any {
        it.category == EffectCategory.AUTO && it.timing == AutoTiming.TRIGGER
      }
      if (hasAutoTrigger) {
        ctx.semantic(STEP_FIELD_FORBIDDEN, "$path.event_activation",
          "event_activation.window=TRIGGER must not duplicate AUTO timing TRIGGER")
      }
    }
  }
  ability.effects.forEachIndexed { j, effect ->
    validateEffect(effect, "$path.effects[$j]", ctx)
  }
}