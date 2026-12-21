package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.PlayerId

data class PlayerState(
  val playerId: PlayerId,
  val deck: AreaState = AreaState.EMPTY,
  val donDeck: AreaState = AreaState.EMPTY,
  val hand: AreaState = AreaState.EMPTY,
  val trash: AreaState = AreaState.EMPTY,
  val leaderArea: AreaState = AreaState.EMPTY,
  val characterArea: AreaState = AreaState.EMPTY,
  val stageArea: AreaState = AreaState.EMPTY,
  val costArea: AreaState = AreaState.EMPTY,
  val lifeArea: AreaState = AreaState.EMPTY,
)