package com.lucasalfare.floptcg.core

sealed class GameError(message: String) : Throwable(message) {
  class RuleViolation(message: String) : GameError(message)
  class InvalidInput(message: String) : GameError(message)
  open class CardDataError(message: String) : GameError(message)
  class InvariantViolation(message: String) : GameError(message)
  class EngineFailure(message: String) : GameError(message)
}