package com.lucasalfare.floptcg.core

sealed class GameError(
  message: String, cause: Throwable? = null
) : Throwable(message, cause) {

  class RuleViolation(message: String) : GameError(message)

  class InvalidInput(message: String) : GameError(message)

  class CardDataError(message: String) : GameError(message)

  class InvariantViolation(message: String) : GameError(message)

  class EngineFailure(
    message: String, cause: Throwable? = null
  ) : GameError(message, cause)
}