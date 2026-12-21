package com.lucasalfare.floptcg.event

import com.lucasalfare.floptcg.core.BattleId
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.EventId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.GamePhase
import com.lucasalfare.floptcg.core.PlayerId

data class AreaLocation(val player: PlayerId, val area: GameArea)

data class EventSnapshot(
  val donInCostArea: Map<PlayerId, Int> = emptyMap(),
  val donAttachedByCard: Map<CardInstanceId, Int> = emptyMap(),
  val donInDeck: Map<PlayerId, Int> = emptyMap(),
  val leaderLife: Map<PlayerId, Int> = emptyMap(),
  val deckSize: Map<PlayerId, Int> = emptyMap(),
)

data class GameEventContext(
  val eventId: EventId,
  val sequence: Long,
  val turnNumber: Int,
  val phase: GamePhase,
  val turnPlayer: PlayerId,
  val nonTurnPlayer: PlayerId,
  val battleId: BattleId? = null,
  val snapshot: EventSnapshot = EventSnapshot(),
)