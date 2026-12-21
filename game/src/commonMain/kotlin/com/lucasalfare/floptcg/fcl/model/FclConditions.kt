package com.lucasalfare.floptcg.fcl.model

import com.lucasalfare.floptcg.core.CardColor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class TestKind {
  PROPERTY_COMPARE, PLAYER_TURN, DON_GIVEN_TO_SOURCE, DON_IN_FIELD, AREA_COUNT, OBJECT_COUNT, SUM_COST, EVENT_ACTIVATED_BY, COLOR_SET_COMPARE, INSTANCE_IDENTITY_COMPARE,
}

@Serializable
data class Condition(
  val all: List<Condition>? = null,
  val any: List<Condition>? = null,
  val not: Condition? = null,
  val test: TestKind? = null,
  val property: PropertyName? = null,
  val subject: Reference? = null,
  val operator: CompareOperator? = null,
  val value: Value? = null,
  val minimum: Long? = null,
  val maximum: Long? = null,
  val player: Reference? = null,
  val area: FclArea? = null,
  @SerialName("object") val objectKind: CardObjectKind? = null,
  val areas: List<Reference>? = null,
  val filter: Condition? = null,
  val relation: String? = null,
  val colors: List<CardColor>? = null,
  @SerialName("subject_a") val subjectA: Reference? = null,
  @SerialName("subject_b") val subjectB: Reference? = null,
  @SerialName("other_subject") val otherSubject: Reference? = null,
)