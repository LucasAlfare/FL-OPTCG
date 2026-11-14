package com.lucasalfare.opcg.flcl.validation

import com.lucasalfare.opcg.card.OfficialCardNumber
import com.lucasalfare.opcg.core.AbilityId
import com.lucasalfare.opcg.core.EffectId
import com.lucasalfare.opcg.flcl.model.FlclRuleRef

enum class ValidationCategory {
  TOML_SYNTAX, TOML_CONVERSION, STRUCTURAL, REFERENTIAL, SEMANTIC, NORMATIVE
}

enum class ValidationSeverity {
  ERROR, WARNING
}

@JvmInline
value class ValidationCode(val value: String) {
  init {
    require(CODE_PATTERN.matches(value)) {
      "validation code must match ${CODE_PATTERN.pattern}, got '$value'"
    }
  }

  companion object {
    private val CODE_PATTERN = Regex("""[A-Z][A-Z0-9_]*""")
  }
}

data class ValidationLocation(
  val document: String? = null,
  val card: OfficialCardNumber? = null,
  val abilityId: AbilityId? = null,
  val effectId: EffectId? = null,
  val stepId: String? = null,
  val field: String? = null,
  val reference: FlclRuleRef? = null,
  val line: Int? = null,
  val column: Int? = null
) {
  init {
    if (document != null) require(document.isNotBlank()) { "location document must not be blank when present" }
    if (stepId != null) require(stepId.isNotBlank()) { "location step_id must not be blank when present" }
    if (field != null) require(field.isNotBlank()) { "location field must not be blank when present" }
    if (line != null) require(line >= 1) { "location line must be at least 1" }
    if (column != null) require(column >= 1) { "location column must be at least 1" }
    require(column == null || line != null) { "location column requires line" }
  }

  companion object {
    val NONE = ValidationLocation()
  }
}

data class ValidationIssue(
  val code: ValidationCode,
  val category: ValidationCategory,
  val severity: ValidationSeverity,
  val message: String,
  val location: ValidationLocation = ValidationLocation.NONE
) {
  init {
    require(message.isNotBlank()) { "validation message must not be blank" }
  }
}