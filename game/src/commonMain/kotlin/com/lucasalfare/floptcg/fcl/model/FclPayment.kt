package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.Serializable

enum class PaymentKind {
  REST_DON, DON_MINUS, REST_CARD, TRASH_HAND_CARD, RETURN_CHARACTER_TO_OWNER_HAND, ADD_LIFE_TO_HAND, PLACE_HAND_CARD_BOTTOM_DECK,
}

@Serializable
data class Payment(
  val kind: PaymentKind,
  val optional: Boolean? = null,
  val quantity: Quantity? = null,
  val subject: Reference? = null,
  val payer: Reference? = null,
  val selection: Selection? = null,
)