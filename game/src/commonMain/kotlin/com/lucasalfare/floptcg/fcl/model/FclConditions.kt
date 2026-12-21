package com.lucasalfare.floptcg.fcl.model

import com.lucasalfare.floptcg.core.CardColor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class TestKind {
  PROPERTY_COMPARE, PLAYER_TURN, DON_GIVEN_TO_SOURCE, DON_IN_FIELD,
  AREA_COUNT, OBJECT_COUNT, SUM_COST, EVENT_ACTIVATED_BY,
  COLOR_SET_COMPARE, INSTANCE_IDENTITY_COMPARE,
}

@Serializable
data class Condition(
  val all: List<Condition>? = null,
  val any: List<Condition>? = null,
  val not: Condition? = null,
  val test: Test? = null,
)

@Serializable
data class Test(
  val kind: TestKind,
  @SerialName("property_compare") val propertyCompare: PropertyCompare? = null,
  @SerialName("player_turn") val playerTurn: PlayerTurn? = null,
  @SerialName("don_given_to_source") val donGivenToSource: DonGivenToSource? = null,
  @SerialName("don_in_field") val donInField: DonInField? = null,
  @SerialName("area_count") val areaCount: AreaCount? = null,
  @SerialName("object_count") val objectCount: ObjectCount? = null,
  @SerialName("sum_cost") val sumCost: SumCostTest? = null,
  @SerialName("event_activated_by") val eventActivatedBy: EventActivatedBy? = null,
  @SerialName("color_set_compare") val colorSetCompare: ColorSetCompare? = null,
  @SerialName("instance_identity_compare")
  val instanceIdentityCompare: InstanceIdentityCompare? = null,
)

@Serializable
data class PropertyCompare(
  val property: PropertyName,
  val subject: Reference,
  val operator: CompareOperator,
  val value: Value? = null,
  val minimum: Long? = null,
  val maximum: Long? = null,
)

@Serializable
data class PlayerTurn(
  val player: PlayerRole,
)

@Serializable
data class DonGivenToSource(
  val subject: Reference? = null,
  val operator: CompareOperator? = null,
  val value: Value? = null,
)

@Serializable
data class DonInField(
  val player: PlayerRole,
  val operator: CompareOperator? = null,
  val value: Value? = null,
)

@Serializable
data class AreaCount(
  val player: PlayerRole,
  val area: FclArea,
  val operator: CompareOperator? = null,
  val value: Value? = null,
)

@Serializable
data class ObjectCount(
  val player: PlayerRole,
  val area: FclArea,
  @SerialName("object") val objectKind: CardObjectKind? = null,
  val filter: Condition? = null,
  val operator: CompareOperator? = null,
  val value: Value? = null,
)

@Serializable
data class SumCostTest(
  val player: PlayerRole,
  val area: FclArea,
  val filter: Condition? = null,
  val operator: CompareOperator? = null,
  val value: Value? = null,
)

@Serializable
data class EventActivatedBy(
  val player: PlayerRole,
)

@Serializable
data class ColorSetCompare(
  val subject: Reference,
  val relation: ColorSetRelation,
  val colors: List<CardColor>,
)

@Serializable
data class InstanceIdentityCompare(
  @SerialName("subject_a") val subjectA: Reference,
  @SerialName("subject_b") val subjectB: Reference,
  val relation: InstanceIdentityRelation,
)