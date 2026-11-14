package com.lucasalfare.opcg.flcl.validation

data class ValidationResult(
  val issues: List<ValidationIssue> = emptyList()
) {
  val errors: List<ValidationIssue>
    get() = issues.filter { it.severity == ValidationSeverity.ERROR }

  val warnings: List<ValidationIssue>
    get() = issues.filter { it.severity == ValidationSeverity.WARNING }

  val isSuccess: Boolean
    get() = errors.isEmpty()

  fun issuesIn(category: ValidationCategory): List<ValidationIssue> = issues.filter { it.category == category }

  fun hasErrorsIn(category: ValidationCategory): Boolean =
    issuesIn(category).any { it.severity == ValidationSeverity.ERROR }

  fun hasErrorsBefore(category: ValidationCategory): Boolean = errors.any { it.category.ordinal < category.ordinal }

  operator fun plus(other: ValidationResult): ValidationResult = ValidationResult(issues + other.issues)

  companion object {
    val SUCCESS = ValidationResult()

    fun of(vararg issues: ValidationIssue): ValidationResult = ValidationResult(issues.toList())

    fun merge(results: Iterable<ValidationResult>): ValidationResult = ValidationResult(results.flatMap { it.issues })
  }
}