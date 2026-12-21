package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId

data class AreaState(
  val cards: List<CardInstanceId> = emptyList(),
  val dons: List<DonInstanceId> = emptyList(),
) {
  init {
    require(cards.isEmpty() || dons.isEmpty()) {
      "AreaState holds either cards or dons, not both"
    }
  }

  companion object {
    val EMPTY = AreaState()
    fun ofCards(items: List<CardInstanceId>) = AreaState(cards = items)
    fun ofDons(items: List<DonInstanceId>) = AreaState(dons = items)
  }
}