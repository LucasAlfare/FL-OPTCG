package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.fcl.decoder.CardDocumentDecodeResult
import com.lucasalfare.floptcg.fcl.decoder.CardDocumentDecoder
import com.lucasalfare.floptcg.fcl.decoder.FclDecodingError
import com.lucasalfare.floptcg.fcl.model.CardDocument
import com.lucasalfare.floptcg.fcl.validation.FclValidationError
import com.lucasalfare.floptcg.fcl.validation.FclValidationStatus
import com.lucasalfare.floptcg.fcl.validation.FclValidator

object CardLoader {
  fun load(documents: List<DocumentInput>): CardLoadReport {
    val processed = documents.map { process(it) }
    val duplicateNumbers = findDuplicateNumbers(processed)
    val executables = mutableMapOf<String, CardProgram>()
    val results = mutableListOf<DocumentLoadResult>()

    for (p in processed) {
      val outcome = p.outcome
      val result = when (outcome) {
        is Outcome.Executable -> {
          val number = outcome.document.card.number
          if (number in duplicateNumbers) {
            DocumentLoadResult.DuplicateNumber(p.input.documentId, number)
          } else {
            executables[number] = CardProgram(outcome.document)
            DocumentLoadResult.Executable(p.input.documentId, number)
          }
        }
        is Outcome.Blocked -> DocumentLoadResult.Blocked(
          p.input.documentId, outcome.number, outcome.status, outcome.errors
        )
        is Outcome.Invalid -> DocumentLoadResult.Invalid(
          p.input.documentId, outcome.number, outcome.errors
        )
        is Outcome.DecodeFailure -> DocumentLoadResult.DecodeFailure(
          p.input.documentId, outcome.error
        )
      }
      results += result
    }

    return CardLoadReport(CardCatalog(executables), results)
  }

  private data class Processed(val input: DocumentInput, val outcome: Outcome)

  private sealed class Outcome {
    data class Executable(val document: CardDocument) : Outcome()
    data class Blocked(
      val number: String,
      val status: FclValidationStatus,
      val errors: List<FclValidationError>,
    ) : Outcome()
    data class Invalid(
      val number: String?,
      val errors: List<FclValidationError>,
    ) : Outcome()
    data class DecodeFailure(val error: FclDecodingError) : Outcome()
  }

  private fun process(input: DocumentInput): Processed {
    val outcome = when (val decoded = CardDocumentDecoder.decode(input.documentId, input.text)) {
      is CardDocumentDecodeResult.Failure -> Outcome.DecodeFailure(decoded.error)
      is CardDocumentDecodeResult.Success -> {
        val report = FclValidator.validate(decoded.document)
        when (report.status) {
          FclValidationStatus.EXECUTABLE -> Outcome.Executable(decoded.document)
          FclValidationStatus.BLOCKED_NORMATIVE,
          FclValidationStatus.BLOCKED_CAPABILITY,
          FclValidationStatus.INVALID_SOURCE,
          FclValidationStatus.NON_GAME_TEXT -> Outcome.Blocked(
            decoded.document.card.number, report.status, report.errors
          )
          FclValidationStatus.INVALID -> Outcome.Invalid(
            decoded.document.card.number, report.errors
          )
        }
      }
    }
    return Processed(input, outcome)
  }

  private fun findDuplicateNumbers(processed: List<Processed>): Set<String> {
    val seen = mutableSetOf<String>()
    val duplicates = mutableSetOf<String>()
    for (p in processed) {
      val outcome = p.outcome
      if (outcome is Outcome.Executable) {
        val number = outcome.document.card.number
        if (!seen.add(number)) duplicates += number
      }
    }
    return duplicates
  }
}