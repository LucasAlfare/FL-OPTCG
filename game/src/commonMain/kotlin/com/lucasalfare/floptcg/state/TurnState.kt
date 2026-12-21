package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.GamePhase
import com.lucasalfare.floptcg.core.PlayerId

data class TurnState(
  val turnPlayer: PlayerId,
  val turnNumber: Int,
  val phase: GamePhase,
  val isFirstTurnOfGame: Boolean,
  val isTurnPlayersFirstTurn: Boolean,
)