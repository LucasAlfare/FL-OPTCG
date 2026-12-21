package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.BattleId
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.PlayerId

enum class BattlePhase {
  ATTACK_DECLARED,
  BLOCKER_DECLARATION,
  COUNTER,
  DAMAGE,
  ENDED,
}

data class BattleState(
  val battleId: BattleId,
  val attacker: CardInstanceId,
  val originalTarget: CardInstanceId,
  val currentTarget: CardInstanceId,
  val defendingPlayer: PlayerId,
  val phase: BattlePhase,
  val blockerUsed: CardInstanceId? = null,
)