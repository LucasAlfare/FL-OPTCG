package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.fcl.decoder.FclDecodingError
import com.lucasalfare.floptcg.fcl.validation.FclValidationError
import com.lucasalfare.floptcg.fcl.validation.FclValidationStatus

data class DocumentInput(
  val documentId: String,
  val text: String,
)

data class CardLoadReport(
  val catalog: CardCatalog,
  val results: List<DocumentLoadResult>,
) {
  val executableNumbers: Set<String> get() = catalog.numbers()
  val blocked: List<DocumentLoadResult.Blocked> get() =
    results.filterIsInstance<DocumentLoadResult.Blocked>()
  val duplicates: List<DocumentLoadResult.DuplicateNumber> get() =
    results.filterIsInstance<DocumentLoadResult.DuplicateNumber>()
}

sealed class DocumentLoadResult {
  abstract val documentId: String

  data class Executable(
    override val documentId: String,
    val number: String,
  ) : DocumentLoadResult()

  data class Blocked(
    override val documentId: String,
    val number: String,
    val status: FclValidationStatus,
    val errors: List<FclValidationError>,
  ) : DocumentLoadResult()

  data class Invalid(
    override val documentId: String,
    val number: String?,
    val errors: List<FclValidationError>,
  ) : DocumentLoadResult()

  data class DecodeFailure(
    override val documentId: String,
    val error: FclDecodingError,
  ) : DocumentLoadResult()

  data class DuplicateNumber(
    override val documentId: String,
    val number: String,
  ) : DocumentLoadResult()
}