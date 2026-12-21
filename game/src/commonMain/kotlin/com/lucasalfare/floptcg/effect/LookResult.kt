package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.PlayerId

data class LookResult(
  val cards: List<CardInstanceId>,
  val stepId: String? = null,
  val viewedBy: PlayerId? = null,
  val area: ResolvedReference.Area? = null,
  val occurrenceSequence: Long? = null,
  val movedCardIds: Set<CardInstanceId> = emptySet(),
) {
  init {
    require(cards.distinct().size == cards.size) {
      "A LOOK result cannot contain the same card instance more than once"
    }
    require(movedCardIds.all { it in cards }) {
      "Movement history for a LOOK can only contain cards from that LOOK"
    }
  }
}
