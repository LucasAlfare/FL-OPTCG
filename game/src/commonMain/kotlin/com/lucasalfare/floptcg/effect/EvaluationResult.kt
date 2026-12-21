package com.lucasalfare.floptcg.effect

enum class EvaluationErrorCode {
  INVALID_EXPRESSION, MISSING_CONTEXT, INVALID_CONTEXT, REFERENCE_NOT_FOUND, REFERENCE_OUT_OF_CONTEXT, REFERENCE_TYPE_MISMATCH, SELECTION_NOT_FOUND, SELECTION_CARDINALITY_INVALID, INFORMATION_NOT_AVAILABLE, PROPERTY_NOT_AVAILABLE, VALUE_TYPE_MISMATCH, OPERATOR_NOT_SUPPORTED, ARITHMETIC_OVERFLOW,
}

data class EvaluationError(
  val code: EvaluationErrorCode,
  val message: String,
  val path: String? = null,
)

sealed interface EvaluationResult<out T> {
  data class Success<T>(val value: T) : EvaluationResult<T>
  data class Failure(val error: EvaluationError) : EvaluationResult<Nothing>
}

internal fun <T> success(value: T) = EvaluationResult.Success(value)

internal fun failure(
  code: EvaluationErrorCode,
  message: String,
  path: String? = null,
) = EvaluationResult.Failure(EvaluationError(code, message, path))

internal inline fun <T, R> EvaluationResult<T>.flatMap(
  transform: (T) -> EvaluationResult<R>,
): EvaluationResult<R> = when (this) {
  is EvaluationResult.Success -> transform(value)
  is EvaluationResult.Failure -> this
}

internal inline fun <T, R> EvaluationResult<T>.map(
  transform: (T) -> R,
): EvaluationResult<R> = when (this) {
  is EvaluationResult.Success -> success(transform(value))
  is EvaluationResult.Failure -> this
}

internal fun EvaluationResult<*>.asFailure(): EvaluationResult.Failure =
  this as? EvaluationResult.Failure ?: error("Expected an evaluation failure")
