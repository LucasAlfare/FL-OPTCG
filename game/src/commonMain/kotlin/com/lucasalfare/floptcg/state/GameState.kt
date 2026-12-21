package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.core.SessionStatus

data class GameState(
  val cards: Map<CardInstanceId, CardInstance> = emptyMap(),
  val dons: Map<DonInstanceId, DonInstance> = emptyMap(),
  val players: Map<PlayerId, PlayerState> = emptyMap(),
  val turnState: TurnState? = null,
  val battleState: BattleState? = null,
  val activeEffects: List<ActiveEffectInstance> = emptyList(),
  val sessionStatus: SessionStatus = SessionStatus.ONGOING,
  val winner: PlayerId? = null,
  val nextCardId: Long = 1L,
  val nextDonId: Long = 1L,
  val nextBattleId: Long = 1L,
)