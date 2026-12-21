package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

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

enum class DonCountScope { FIELD, COST_AREA, DON_DECK }
enum class CardObjectKind { CARD, DON }

enum class ReferenceForm {
  SOURCE, EVENT_OBJECT, PLAYER, AREA, SELECTED_OBJECT, SELECTED_SET, TEXT_DESIGNATED_OBJECT, ATTACKER, ATTACK_TARGET, BATTLE, TOP_CARD, CANDIDATE,
}

@Serializable
data class Reference(
  val kind: ReferenceForm,
  val role: PlayerRole? = null,
  val player: Reference? = null,
  @SerialName("name") val areaName: FclArea? = null,
  val selection: String? = null,
  val designation: String? = null,
  val area: Reference? = null,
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
    val jsonDecoder =
      decoder as? JsonDecoder ?: throw SerializationException("LiteralValueSerializer requires JsonDecoder")
    val element = jsonDecoder.decodeJsonElement()
    if (element !is JsonPrimitive) {
      throw SerializationException("LiteralValue must be primitive, got $element")
    }
    return when {
      element.isString -> LiteralValue.Str(element.content)
      element.booleanOrNull != null -> LiteralValue.BoolVal(element.boolean)
      element.longOrNull != null -> LiteralValue.IntVal(element.long)
      else -> throw SerializationException("Unsupported literal primitive: $element")
    }
  }
}

@Serializable
data class CountArea(
  val player: Reference,
  val area: FclArea,
)

@Serializable
data class CountObjects(
  val player: Reference? = null,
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
  val player: Reference? = null,
  val area: FclArea,
  val filter: Condition? = null,
)

@Serializable
data class CountSource(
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

@Serializable(with = ValueSerializer::class)
data class Value(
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

@Serializable
private data class ValueObject(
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

object ValueSerializer : KSerializer<Value> {
  private val delegate = ValueObject.serializer()
  override val descriptor: SerialDescriptor = delegate.descriptor

  override fun serialize(encoder: Encoder, value: Value) {
    encoder.encodeSerializableValue(
      delegate, ValueObject(
        literal = value.literal,
        property = value.property,
        countArea = value.countArea,
        countObjects = value.countObjects,
        countSelection = value.countSelection,
        donCount = value.donCount,
        donGiven = value.donGiven,
        sumCost = value.sumCost,
        countGroups = value.countGroups,
        scale = value.scale,
      )
    )
  }

  override fun deserialize(decoder: Decoder): Value {
    val jsonDecoder = decoder as? JsonDecoder ?: throw SerializationException("ValueSerializer requires JsonDecoder")
    return when (val element = jsonDecoder.decodeJsonElement()) {
      is JsonPrimitive -> {
        val literal = when {
          element.isString -> LiteralValue.Str(element.content)
          element.booleanOrNull != null -> LiteralValue.BoolVal(element.boolean)
          element.longOrNull != null -> LiteralValue.IntVal(element.long)
          else -> throw SerializationException("Unsupported value primitive: $element")
        }
        Value(literal = literal)
      }

      is JsonObject -> {
        val obj = Json.decodeFromJsonElement(delegate, element)
        Value(
          literal = obj.literal,
          property = obj.property,
          countArea = obj.countArea,
          countObjects = obj.countObjects,
          countSelection = obj.countSelection,
          donCount = obj.donCount,
          donGiven = obj.donGiven,
          sumCost = obj.sumCost,
          countGroups = obj.countGroups,
          scale = obj.scale,
        )
      }

      else -> throw SerializationException("Unsupported value: $element")
    }
  }
}