package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.fcl.model.CardObjectKind
import com.lucasalfare.floptcg.fcl.model.Information

enum class SelectionCardinality {
  SINGLE_OBJECT,
  OBJECT_SET,
}

data class SelectionResult(
  val cards: List<CardInstanceId> = emptyList(),
  val dons: List<DonInstanceId> = emptyList(),
  val stepId: String? = null,
  val information: Information? = null,
  val informationStep: String? = null,
  val chooser: PlayerId? = null,
  val orderChooser: PlayerId? = null,
  val areas: List<ResolvedReference.Area> = emptyList(),
  val informationRecipients: Set<PlayerId> = emptySet(),
  val isPublicInformation: Boolean = false,
  val orderedBy: PlayerId? = null,
  val occurrenceSequence: Long? = null,
  val objectKind: CardObjectKind? = null,
) {
  init {
    require(cards.isEmpty() || dons.isEmpty()) {
      "A selection cannot mix CARD and DON objects"
    }
    require(cards.distinct().size == cards.size) {
      "A selection cannot contain the same card instance more than once"
    }
    require(dons.distinct().size == dons.size) {
      "A selection cannot contain the same DON instance more than once"
    }
    require(objectKind == null || cards.isEmpty() || objectKind == CardObjectKind.CARD) {
      "A DON selection cannot contain CARD instances"
    }
    require(objectKind == null || dons.isEmpty() || objectKind == CardObjectKind.DON) {
      "A CARD selection cannot contain DON instances"
    }
  }

  val size: Int
    get() = cards.size + dons.size

  val cardinality: SelectionCardinality
    get() = if (size == 1) SelectionCardinality.SINGLE_OBJECT else SelectionCardinality.OBJECT_SET
}
