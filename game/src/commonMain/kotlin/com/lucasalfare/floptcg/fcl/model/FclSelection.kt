package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class QuantityKind { FIXED, UP_TO, DYNAMIC, ALL }

@Serializable
data class Quantity(
  val mode: QuantityKind,
  val value: Value? = null,
  val maximum: Value? = null,
  val dynamic: Value? = null,
)

enum class Information {
  PUBLIC_INFORMATION, OWNER_PRIVATE_INFORMATION, LOOKED_BY_CHOOSER, REVEALED_TO_CHOOSER, FACE_DOWN_UNVERIFIABLE,
}

@Serializable
data class Selection(
  @SerialName("object") val objectKind: CardObjectKind? = null,
  val areas: List<Reference>? = null,
  val filter: Condition? = null,
  val quantity: Quantity? = null,
  val chooser: Reference? = null,
  val information: Information? = null,
  @SerialName("information_step") val informationStep: String? = null,
  @SerialName("order_chooser") val orderChooser: Reference? = null,
)