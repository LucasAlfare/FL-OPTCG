package com.lucasalfare.floptcg.fcl.validation

enum class FclValidationStatus {
  EXECUTABLE, BLOCKED_NORMATIVE, BLOCKED_CAPABILITY, INVALID_SOURCE, NON_GAME_TEXT, INVALID,
}

data class FclValidationReport(
  val status: FclValidationStatus,
  val errors: List<FclValidationError>,
) {
  val isValid: Boolean get() = errors.isEmpty()
  val isExecutable: Boolean get() = status == FclValidationStatus.EXECUTABLE
}