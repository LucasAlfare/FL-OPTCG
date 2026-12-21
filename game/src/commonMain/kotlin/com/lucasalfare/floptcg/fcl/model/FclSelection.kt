package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class QuantityKind { FIXED, UP_TO, DYNAMIC, ALL }

@Serializable
data class Quantity(
  val kind: QuantityKind,
  val fixed: Int? = null,
  @SerialName("up_to") val upTo: Int? = null,
  val dynamic: Value? = null,
)

enum class Information {
  PUBLIC_INFORMATION,
  OWNER_PRIVATE_INFORMATION,
  LOOKED_BY_CHOOSER,
  REVEALED_TO_CHOOSER,
  FACE_DOWN_UNVERIFIABLE,
}