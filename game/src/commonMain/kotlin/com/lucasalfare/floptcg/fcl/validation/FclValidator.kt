package com.lucasalfare.floptcg.fcl.validation

import com.lucasalfare.floptcg.fcl.model.CardDocument
import com.lucasalfare.floptcg.fcl.model.TranslationStatus

internal class FclValidationContext(
  val documentVersion: List<Int>?,
) {
  private val _errors = mutableListOf<FclValidationError>()
  val errors: List<FclValidationError> get() = _errors

  fun report(layer: FclValidationLayer, code: FclValidationErrorCode, path: String, message: String) {
    _errors += FclValidationError(layer, code, path, message)
  }

  fun structure(code: FclValidationErrorCode, path: String, message: String) =
    report(FclValidationLayer.STRUCTURE, code, path, message)

  fun reference(code: FclValidationErrorCode, path: String, message: String) =
    report(FclValidationLayer.REFERENCE, code, path, message)

  fun semantic(code: FclValidationErrorCode, path: String, message: String) =
    report(FclValidationLayer.SEMANTIC, code, path, message)

  fun document(code: FclValidationErrorCode, path: String, message: String) =
    report(FclValidationLayer.DOCUMENT, code, path, message)

  fun requireMinVersion(min: String, path: String, feature: String): Boolean {
    val docV = documentVersion ?: return false
    val minV = parseVersion(min) ?: return false
    if (compareVersions(docV, minV) < 0) {
      semantic(
        FclValidationErrorCode.VERSION_CONSTRUCT_MISMATCH, path,
        "$feature requires language_version >= $min, document declares ${docV.joinToString(".")}"
      )
      return false
    }
    return true
  }
}

object FclValidator {
  private val MAX_SUPPORTED_VERSION = parseVersion("1.10.0")!!

  fun validate(document: CardDocument): FclValidationReport {
    val parsedVersion = parseVersion(document.languageVersion)
    val ctx = FclValidationContext(parsedVersion)

    if (parsedVersion == null) {
      ctx.structure(
        FclValidationErrorCode.UNSUPPORTED_LANGUAGE_VERSION, "language_version",
        "cannot parse language_version '${document.languageVersion}'"
      )
    } else if (compareVersions(parsedVersion, MAX_SUPPORTED_VERSION) > 0) {
      ctx.structure(
        FclValidationErrorCode.UNSUPPORTED_LANGUAGE_VERSION, "language_version",
        "language_version '${document.languageVersion}' exceeds supported max 1.10.0"
      )
    }
    if (document.format != "FL_CARD_LANGUAGE") {
      ctx.structure(
        FclValidationErrorCode.INVALID_FORMAT, "format",
        "format must be 'FL_CARD_LANGUAGE', got '${document.format}'"
      )
    }

    validateDocumentStructure(document, ctx)
    validateDocumentReferences(document, ctx)
    validateDocumentSemantics(document, ctx)

    val status = computeStatus(document, ctx.errors)
    return FclValidationReport(status, ctx.errors.toList())
  }

  private fun computeStatus(doc: CardDocument, errors: List<FclValidationError>): FclValidationStatus {
    if (errors.isNotEmpty()) return FclValidationStatus.INVALID
    return when (doc.translation.status) {
      TranslationStatus.SUPPORTED -> FclValidationStatus.EXECUTABLE
      TranslationStatus.BLOCKED_NORMATIVE -> FclValidationStatus.BLOCKED_NORMATIVE
      TranslationStatus.BLOCKED_CAPABILITY -> FclValidationStatus.BLOCKED_CAPABILITY
      TranslationStatus.INVALID_SOURCE -> FclValidationStatus.INVALID_SOURCE
      TranslationStatus.NON_GAME_TEXT -> FclValidationStatus.NON_GAME_TEXT
    }
  }
}

internal fun parseVersion(s: String): List<Int>? {
  if (s.isBlank()) return null
  val parts = s.split(".")
  if (parts.any { it.isEmpty() }) return null
  val nums = parts.map { it.toIntOrNull() ?: return null }
  if (nums.any { it < 0 }) return null
  return nums
}

internal fun compareVersions(a: List<Int>, b: List<Int>): Int {
  val n = maxOf(a.size, b.size)
  for (i in 0 until n) {
    val av = a.getOrElse(i) { 0 }
    val bv = b.getOrElse(i) { 0 }
    if (av != bv) return av - bv
  }
  return 0
}