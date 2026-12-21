package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

enum class PlayerRole {
  YOU, OPPONENT, TURN_PLAYER, NON_TURN_PLAYER, CONTEXT_PLAYER, OWNER, CONTROLLER, ACTIVATOR, CHOOSER, EXECUTOR, AFFECTED,
}

enum class FclArea {
  DECK, DON_DECK, HAND, TRASH, LEADER_AREA, CHARACTER_AREA, STAGE_AREA, COST_AREA, LIFE_AREA,
}

enum class FclState { ACTIVE, RESTED }
enum class FclFace { FACE_UP, FACE_DOWN }
enum class FclPosition { TOP, BOTTOM, NORMAL }

enum class CompareOperator { EQ, GT, GTE, LT, LTE, INCLUSIVE_RANGE }

enum class PropertyName {
  CATEGORY, NAME, COLOR, TYPE, ATTRIBUTE, POWER, BASE_POWER, COST, BASE_COST, LEADER_LIFE, COUNTER, STATE, AREA, PLAYER_CONTEXT, OWNER, CONTROLLER, KEYWORD_EFFECT, KEYWORD, DON_GIVEN_TO_CARD,
}

enum class ColorSetRelation { DISJOINT, OVERLAPS, EQUAL }
enum class InstanceIdentityRelation { SAME, DIFFERENT }
enum class DonCountScope { FIELD, COST_AREA, DON_DECK }
enum class CardObjectKind { CARD, DON }

enum class ReferenceForm {
  SOURCE, EVENT_OBJECT, PLAYER, AREA, SELECTED_OBJECT, SELECTED_SET, TEXT_DESIGNATED_OBJECT, ATTACKER, ATTACK_TARGET, BATTLE, TOP_CARD, CANDIDATE,
}

enum class ValueKind {
  LITERAL, PROPERTY, COUNT_AREA, COUNT_OBJECTS, COUNT_SELECTION, DON_COUNT, DON_GIVEN, SUM_COST, COUNT_GROUPS, SCALE,
}

enum class CountSourceKind {
  COUNT_AREA, COUNT_OBJECTS, COUNT_SELECTION, DON_COUNT, DON_GIVEN,
}

@Serializable
data class Reference(
  val kind: ReferenceForm,
  val role: PlayerRole? = null,
  val player: PlayerRole? = null,
  @SerialName("name") val areaName: FclArea? = null,
  val selection: String? = null,
  val designation: String? = null,
  val area: FclArea? = null,
)

@Serializable(with = LiteralValueSerializer::class)
sealed class LiteralValue {
  data class Str(val value: String) : LiteralValue()
  data class IntVal(val value: Long) : LiteralValue()
  data class BoolVal(val value: Boolean) : LiteralValue()
}

object LiteralValueSerializer : KSerializer<LiteralValue> {
  override val descriptor: SerialDescriptor =
    buildClassSerialDescriptor("com.lucasalfare.floptcg.fcl.model.LiteralValue")

  override fun serialize(encoder: Encoder, value: LiteralValue) {
    when (value) {
      is LiteralValue.Str -> encoder.encodeString(value.value)
      is LiteralValue.IntVal -> encoder.encodeLong(value.value)
      is LiteralValue.BoolVal -> encoder.encodeBoolean(value.value)
    }
  }

  override fun deserialize(decoder: Decoder): LiteralValue {
    try {
      return LiteralValue.Str(decoder.decodeString())
    } catch (_: SerializationException) {
    }
    try {
      return LiteralValue.IntVal(decoder.decodeLong())
    } catch (_: SerializationException) {
    }
    try {
      return LiteralValue.BoolVal(decoder.decodeBoolean())
    } catch (_: SerializationException) {
    }
    throw SerializationException("Unsupported literal value")
  }
}

@Serializable
data class CountArea(
  val player: PlayerRole,
  val area: FclArea,
)

@Serializable
data class CountObjects(
  val player: PlayerRole? = null,
  val area: FclArea,
  @SerialName("object") val objectKind: CardObjectKind? = null,
  val filter: Condition? = null,
)

@Serializable
data class CountSelection(
  val selection: String,
)

@Serializable
data class DonCount(
  val scope: DonCountScope,
)

@Serializable
data class DonGiven(
  val subject: Reference,
)

@Serializable
data class SumCost(
  val player: PlayerRole? = null,
  val area: FclArea,
  val filter: Condition? = null,
)

@Serializable
data class CountSource(
  val kind: CountSourceKind,
  @SerialName("count_area") val countArea: CountArea? = null,
  @SerialName("count_objects") val countObjects: CountObjects? = null,
  @SerialName("count_selection") val countSelection: CountSelection? = null,
  @SerialName("don_count") val donCount: DonCount? = null,
  @SerialName("don_given") val donGiven: DonGiven? = null,
)

@Serializable
data class CountGroups(
  @SerialName("count_source") val countSource: CountSource,
  @SerialName("group_size") val groupSize: Int,
)

@Serializable
data class Scale(
  @SerialName("count_source") val countSource: CountSource,
  val multiplier: Int,
)

@Serializable
data class Value(
  val kind: ValueKind,
  val literal: LiteralValue? = null,
  val property: PropertyName? = null,
  @SerialName("count_area") val countArea: CountArea? = null,
  @SerialName("count_objects") val countObjects: CountObjects? = null,
  @SerialName("count_selection") val countSelection: CountSelection? = null,
  @SerialName("don_count") val donCount: DonCount? = null,
  @SerialName("don_given") val donGiven: DonGiven? = null,
  @SerialName("sum_cost") val sumCost: SumCost? = null,
  @SerialName("count_groups") val countGroups: CountGroups? = null,
  val scale: Scale? = null,
)