package com.lucasalfare.floptcg.player

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.state.GameState
import com.lucasalfare.floptcg.state.PlayerState

object PlayerViewBuilder {
  fun build(
    state: GameState,
    recipient: PlayerId,
    legalActions: List<GameAction>,
    pendingRequest: DecisionRequest?,
  ): PlayerView {
    val publicPlayers = state.players.mapValues { (pid, ps) -> toPublicView(pid, ps, state) }
    val ownPlayer = state.players[recipient]
    val ownPrivate = if (ownPlayer != null) {
      toPrivateView(ownPlayer, state)
    } else {
      PrivatePlayerView(hand = emptyList(), life = emptyList())
    }
    val relevantRequest = pendingRequest?.takeIf {
      it.recipient == recipient || it.visibility == RequestVisibility.PUBLIC
    }
    return PlayerView(
      recipient = recipient,
      turnState = state.turnState,
      battleState = state.battleState,
      publicPlayers = publicPlayers,
      ownPrivate = ownPrivate,
      sessionStatus = state.sessionStatus,
      winner = state.winner,
      legalActions = legalActions,
      pendingRequest = relevantRequest,
    )
  }

  private fun toPublicView(pid: PlayerId, ps: PlayerState, state: GameState): PublicPlayerView =
    PublicPlayerView(
      playerId = pid,
      deckCount = ps.deck.cards.size,
      handCount = ps.hand.cards.size,
      lifeCount = ps.lifeArea.cards.size,
      trashCards = ps.trash.cards.mapNotNull { toCardView(it, state) },
      donDeck = ps.donDeck.dons.mapNotNull { toDonView(it, state) },
      leaderArea = ps.leaderArea.cards.mapNotNull { toCardView(it, state) },
      characterArea = ps.characterArea.cards.mapNotNull { toCardView(it, state) },
      stageArea = ps.stageArea.cards.mapNotNull { toCardView(it, state) },
      costArea = ps.costArea.dons.mapNotNull { toDonView(it, state) },
    )

  private fun toPrivateView(ps: PlayerState, state: GameState): PrivatePlayerView =
    PrivatePlayerView(
      hand = ps.hand.cards.mapNotNull { toCardView(it, state) },
      life = ps.lifeArea.cards.mapNotNull { toCardView(it, state) },
    )

  private fun toCardView(id: CardInstanceId, state: GameState): CardView? {
    val card = state.cards[id] ?: return null
    return CardView(
      cardId = card.id,
      number = card.number,
      printingId = card.printingId,
      state = card.state,
      face = card.face,
      owner = card.owner,
      controller = card.controller,
      attachedDonCount = card.attachedDon.size,
    )
  }

  private fun toDonView(id: DonInstanceId, state: GameState): DonView? {
    val don = state.dons[id] ?: return null
    return DonView(
      donId = don.id,
      owner = don.owner,
      state = don.state,
    )
  }
}