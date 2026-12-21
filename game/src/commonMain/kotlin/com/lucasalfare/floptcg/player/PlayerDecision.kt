package com.lucasalfare.floptcg.player

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DecisionId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId

sealed class DecisionPayload {
  data class CardSelection(val cardIds: List<CardInstanceId>) : DecisionPayload()
  data class DonSelection(val donIds: List<DonInstanceId>) : DecisionPayload()
  data class QuantityChoice(val value: Int) : DecisionPayload()
  data class ModeChoice(val optionId: String) : DecisionPayload()
  data class AcceptOrDecline(val accepted: Boolean) : DecisionPayload()
  data class OrderedItems(val items: List<OrderableItem>) : DecisionPayload()
  data class PreGameChoice(val optionId: String) : DecisionPayload()
}

data class PlayerDecision(
  val requestId: DecisionId,
  val player: PlayerId,
  val payload: DecisionPayload,
)