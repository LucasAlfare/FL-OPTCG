package com.lucasalfare.floptcg.rules

import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.state.GameState

sealed interface DonOperationResult {
  val state: GameState
  val movedQuantity: Int
  val events: List<GameEvent>

  data class Success(
    override val state: GameState,
    override val movedQuantity: Int,
    override val events: List<GameEvent>,
  ) : DonOperationResult

  data class Failure(
    override val state: GameState,
    val reason: String,
  ) : DonOperationResult {
    override val movedQuantity: Int = 0
    override val events: List<GameEvent> = emptyList()
  }
}
