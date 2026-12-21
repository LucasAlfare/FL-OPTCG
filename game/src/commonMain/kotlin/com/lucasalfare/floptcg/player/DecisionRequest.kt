package com.lucasalfare.floptcg.player

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DecisionId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId

enum class RequestVisibility {
  RECIPIENT_ONLY,
  PUBLIC,
}

sealed class OrderableItem {
  data class Card(val cardId: CardInstanceId) : OrderableItem()
  data class Don(val donId: DonInstanceId) : OrderableItem()
}

data class ModeOption(val id: String, val description: String)

sealed class DecisionRequestContent {
  abstract val description: String

  data class SelectCards(
    val options: List<CardInstanceId>,
    val minCount: Int,
    val maxCount: Int,
    override val description: String,
  ) : DecisionRequestContent()

  data class SelectDons(
    val options: List<DonInstanceId>,
    val minCount: Int,
    val maxCount: Int,
    override val description: String,
  ) : DecisionRequestContent()

  data class ChooseQuantity(
    val minValue: Int,
    val maxValue: Int,
    override val description: String,
  ) : DecisionRequestContent()

  data class ChooseMode(
    val options: List<ModeOption>,
    override val description: String,
  ) : DecisionRequestContent()

  data class OptionalResolution(
    override val description: String,
  ) : DecisionRequestContent()

  data class OptionalPayment(
    override val description: String,
  ) : DecisionRequestContent()

  data class ReplacementDecision(
    override val description: String,
  ) : DecisionRequestContent()

  data class OrderItems(
    val items: List<OrderableItem>,
    override val description: String,
  ) : DecisionRequestContent()

  data class PreGame(
    val options: List<ModeOption>,
    override val description: String,
  ) : DecisionRequestContent()
}

data class DecisionRequest(
  val decisionId: DecisionId,
  val recipient: PlayerId,
  val content: DecisionRequestContent,
  val visibility: RequestVisibility,
  val contextLabel: String,
)