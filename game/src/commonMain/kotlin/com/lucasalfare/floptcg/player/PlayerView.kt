package com.lucasalfare.floptcg.player

import com.lucasalfare.floptcg.core.CardFace
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.core.SessionStatus
import com.lucasalfare.floptcg.state.BattleState
import com.lucasalfare.floptcg.state.TurnState

data class CardView(
  val cardId: CardInstanceId,
  val number: String,
  val printingId: String?,
  val state: CardState?,
  val face: CardFace,
  val owner: PlayerId,
  val controller: PlayerId,
  val attachedDonCount: Int,
)

data class DonView(
  val donId: DonInstanceId,
  val owner: PlayerId,
  val state: CardState?,
)

data class PublicPlayerView(
  val playerId: PlayerId,
  val deckCount: Int,
  val handCount: Int,
  val lifeCount: Int,
  val trashCards: List<CardView>,
  val donDeck: List<DonView>,
  val leaderArea: List<CardView>,
  val characterArea: List<CardView>,
  val stageArea: List<CardView>,
  val costArea: List<DonView>,
)

data class PrivatePlayerView(
  val hand: List<CardView>,
  val life: List<CardView>,
)

data class PlayerView(
  val recipient: PlayerId,
  val turnState: TurnState?,
  val battleState: BattleState?,
  val publicPlayers: Map<PlayerId, PublicPlayerView>,
  val ownPrivate: PrivatePlayerView,
  val sessionStatus: SessionStatus,
  val winner: PlayerId?,
  val legalActions: List<GameAction>,
  val pendingRequest: DecisionRequest?,
)