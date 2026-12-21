package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.core.CardCategory
import com.lucasalfare.floptcg.fcl.model.BlockerScope
import com.lucasalfare.floptcg.fcl.model.CardDocument
import com.lucasalfare.floptcg.fcl.model.TranslationStatus
import com.lucasalfare.floptcg.fcl.validation.FclValidationErrorCode.*

internal fun validateDocumentStructure(doc: CardDocument, ctx: FclValidationContext) {
  validateCardFields(doc, ctx)
  validatePrintingConsistency(doc, ctx)
  validateTranslationAndBlockers(doc, ctx)
  validateAbilitySourceText(doc, ctx)
}

private fun validateCardFields(doc: CardDocument, ctx: FclValidationContext) {
  val card = doc.card
  if (card.number.isBlank()) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.number", "number is required")
  if (card.name.isBlank()) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.name", "name is required")
  if (card.colors.isEmpty()) ctx.structure(CARD_COLORS_EMPTY, "card.colors", "colors must be non-empty")

  when (card.category) {
    CardCategory.LEADER -> {
      if (card.cost != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.cost", "Leader must not have cost")
      if (card.power == null) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.power", "Leader requires power")
      if (card.life == null) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.life", "Leader requires life")
      if (card.counter != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.counter", "Leader must not have counter")
    }
    CardCategory.CHARACTER -> {
      if (card.cost == null) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.cost", "Character requires cost")
      if (card.power == null) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.power", "Character requires power")
      if (card.life != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.life", "Character must not have life")
    }
    CardCategory.EVENT, CardCategory.STAGE -> {
      if (card.cost == null) ctx.structure(CARD_REQUIRED_FIELD_MISSING, "card.cost", "${card.category} requires cost")
      if (card.power != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.power", "${card.category} must not have power")
      if (card.life != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.life", "${card.category} must not have life")
      if (card.counter != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.counter", "${card.category} must not have counter")
    }
    CardCategory.DON -> {
      if (card.cost != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.cost", "DON must not have cost")
      if (card.power != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.power", "DON must not have power")
      if (card.life != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.life", "DON must not have life")
      if (card.counter != null) ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.counter", "DON must not have counter")
    }
  }

  if (card.attributes != null && card.category != CardCategory.LEADER && card.category != CardCategory.CHARACTER) {
    ctx.structure(CARD_FORBIDDEN_FIELD_PRESENT, "card.attributes", "attributes only allowed for Leader/Character")
  }
}

private fun validatePrintingConsistency(doc: CardDocument, ctx: FclValidationContext) {
  val artIds = doc.editorial.printings.mapNotNull { it.artId }.toSet()
  val defaultId = doc.card.defaultPrintingId
  val overrides = doc.card.printingOverrides

  if (overrides.isEmpty()) {
    if (defaultId != null && defaultId !in artIds) {
      ctx.document(
        PRINTING_DEFAULT_UNRESOLVED, "card.default_printing_id",
        "default_printing_id '$defaultId' does not match any editorial.printings[].art_id"
      )
    }
  } else {
    if (defaultId == null) {
      ctx.document(
        PRINTING_DEFAULT_UNRESOLVED, "card.default_printing_id",
        "default_printing_id is required when printing_overrides is non-empty"
      )
    } else if (defaultId !in artIds) {
      ctx.document(
        PRINTING_DEFAULT_UNRESOLVED, "card.default_printing_id",
        "default_printing_id '$defaultId' does not match any editorial.printings[].art_id"
      )
    }
    val seenOverrideIds = mutableSetOf<String>()
    overrides.forEachIndexed { i, ov ->
      if (!seenOverrideIds.add(ov.printingId)) {
        ctx.document(
          PRINTING_OVERRIDE_DUPLICATE, "card.printing_overrides[$i].printing_id",
          "duplicate printing_id '${ov.printingId}'"
        )
      }
      if (defaultId != null && ov.printingId == defaultId) {
        ctx.document(
          PRINTING_OVERRIDE_FOR_DEFAULT, "card.printing_overrides[$i].printing_id",
          "printing_id '${ov.printingId}' cannot override the default printing"
        )
      }
      if (ov.printingId !in artIds) {
        ctx.document(
          PRINTING_OVERRIDE_UNRESOLVED, "card.printing_overrides[$i].printing_id",
          "printing_id '${ov.printingId}' does not match any editorial.printings[].art_id"
        )
      }
    }
  }

  val seenArtIds = mutableSetOf<String>()
  doc.editorial.printings.forEachIndexed { i, printing ->
    val artId = printing.artId ?: return@forEachIndexed
    if (!seenArtIds.add(artId)) {
      ctx.document(PRINTING_OVERRIDE_DUPLICATE, "editorial.printings[$i].art_id", "duplicate art_id '$artId'")
    }
  }
}

private fun validateTranslationAndBlockers(doc: CardDocument, ctx: FclValidationContext) {
  val translation = doc.translation
  val blockers = translation.blockers

  when (translation.status) {
    TranslationStatus.SUPPORTED -> {
      if (blockers.isNotEmpty()) {
        ctx.document(
          TRANSLATION_SUPPORTED_WITH_BLOCKER, "translation.blockers",
          "SUPPORTED card must not have blockers"
        )
      }
    }
    TranslationStatus.BLOCKED_NORMATIVE,
    TranslationStatus.BLOCKED_CAPABILITY,
    TranslationStatus.INVALID_SOURCE -> {
      if (blockers.isEmpty()) {
        ctx.document(
          TRANSLATION_BLOCKED_WITHOUT_BLOCKER, "translation.blockers",
          "${translation.status} requires at least one blocker"
        )
      }
    }
    TranslationStatus.NON_GAME_TEXT -> {
      val hasGameplay = doc.abilities.any { it.effects.isNotEmpty() }
      if (hasGameplay) {
        ctx.document(
          TRANSLATION_NON_GAME_WITH_ABILITIES, "translation.status",
          "NON_GAME_TEXT card must not have abilities with effects"
        )
      }
    }
  }

  val abilityIds = doc.abilities.map { it.id }.toSet()
  blockers.forEachIndexed { i, blocker ->
    val path = "translation.blockers[$i]"
    when (blocker.scope) {
      BlockerScope.CARD -> {
        if (blocker.abilityId != null) ctx.document(BLOCKER_SCOPE_INCONSISTENT, "$path.ability_id", "CARD scope must not have ability_id")
        if (blocker.effectId != null) ctx.document(BLOCKER_SCOPE_INCONSISTENT, "$path.effect_id", "CARD scope must not have effect_id")
      }
      BlockerScope.ABILITY -> {
        if (blocker.abilityId == null) {
          ctx.document(BLOCKER_SCOPE_INCONSISTENT, "$path.ability_id", "ABILITY scope requires ability_id")
        } else if (blocker.abilityId !in abilityIds) {
          ctx.document(BLOCKER_REF_UNKNOWN, "$path.ability_id", "ability_id '${blocker.abilityId}' does not exist")
        }
        if (blocker.effectId != null) ctx.document(BLOCKER_SCOPE_INCONSISTENT, "$path.effect_id", "ABILITY scope must not have effect_id")
      }
      BlockerScope.EFFECT -> {
        if (blocker.abilityId == null || blocker.effectId == null) {
          ctx.document(BLOCKER_SCOPE_INCONSISTENT, path, "EFFECT scope requires ability_id and effect_id")
        } else {
          val ability = doc.abilities.find { it.id == blocker.abilityId }
          if (ability == null) {
            ctx.document(BLOCKER_REF_UNKNOWN, "$path.ability_id", "ability_id '${blocker.abilityId}' does not exist")
          } else if (ability.effects.none { it.id == blocker.effectId }) {
            ctx.document(
              BLOCKER_REF_UNKNOWN, "$path.effect_id",
              "effect_id '${blocker.effectId}' not found in ability '${blocker.abilityId}'"
            )
          }
        }
      }
    }
  }
}

private fun validateAbilitySourceText(doc: CardDocument, ctx: FclValidationContext) {
  val currentText = doc.source.currentText
  doc.abilities.forEachIndexed { i, ability ->
    if (!currentText.contains(ability.sourceText)) {
      ctx.document(
        ABILITY_SOURCE_TEXT_MISMATCH, "abilities[$i].source_text",
        "source_text is not a substring of source.current_text"
      )
    }
  }
}