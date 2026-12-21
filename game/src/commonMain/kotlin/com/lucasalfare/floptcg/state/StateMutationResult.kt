package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.event.GameEvent

data class AreaRef(val player: PlayerId, val area: com.lucasalfare.floptcg.core.GameArea)

data class InvariantViolation(val code: String, val message: String)

sealed class StateMutationResult {
  data class Success(
    val newState: GameState,
    val events: List<GameEvent>,
  ) : StateMutationResult()

  data class Impossible(val reason: String) : StateMutationResult()

  data class Invalid(val violations: List<InvariantViolation>) : StateMutationResult()
}