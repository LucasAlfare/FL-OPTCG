package com.lucasalfare.floptcg.fcl.model

import com.lucasalfare.floptcg.fcl.model.EditorialExtraValue.BoolVal
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.*

@Serializable
data class Source(
  @SerialName("raw_text") val rawText: String,
  @SerialName("current_text") val currentText: String,
  val language: String,
  val region: String,
  val edition: String? = null,
  val references: List<SourceReference> = emptyList(),
)

@Serializable
data class SourceReference(
  val id: String,
  val kind: ReferenceKind,
  val document: String,
  val url: String,
  val version: String? = null,
  val section: String? = null,
  val date: String? = null,
)

@Serializable
data class Translation(
  val status: TranslationStatus,
  val notes: String? = null,
  val blockers: List<TranslationBlocker> = emptyList(),
)

@Serializable
data class TranslationBlocker(
  val code: String,
  val scope: BlockerScope,
  @SerialName("source_excerpt") val sourceExcerpt: String,
  val reason: String,
  @SerialName("ability_id") val abilityId: String? = null,
  @SerialName("effect_id") val effectId: String? = null,
  val references: List<String>? = null,
)

@Serializable
data class Editorial(
  @SerialName("set_id") val setId: String? = null,
  val rarity: String? = null,
  @SerialName("set_name") val setName: String? = null,
  val printings: List<EditorialPrinting> = emptyList(),
  val extra: Map<String, EditorialExtraValue> = emptyMap(),
)

@Serializable
data class EditorialPrinting(
  @SerialName("set_id") val setId: String? = null,
  val rarity: String? = null,
  @SerialName("art_id") val artId: String? = null,
  val illustrator: String? = null,
  @SerialName("thumbnail_role") val thumbnailRole: ThumbnailRole? = null,
  @SerialName("thumbnail_url") val thumbnailUrl: String? = null,
  val rights: String? = null,
)

@Serializable(with = EditorialExtraValueSerializer::class)
sealed class EditorialExtraValue {
  data class Str(val value: String) : EditorialExtraValue()
  data class LongVal(val value: Long) : EditorialExtraValue()
  data class DoubleVal(val value: Double) : EditorialExtraValue()
  data class BoolVal(val value: Boolean) : EditorialExtraValue()
  data class StrList(val value: List<String>) : EditorialExtraValue()
  data class LongList(val value: List<Long>) : EditorialExtraValue()
  data class DoubleList(val value: List<Double>) : EditorialExtraValue()
  data class BoolList(val value: List<Boolean>) : EditorialExtraValue()
}

object EditorialExtraValueSerializer : KSerializer<EditorialExtraValue> {
  override val descriptor: SerialDescriptor =
    buildClassSerialDescriptor("com.lucasalfare.floptcg.fcl.model.EditorialExtraValue")

  override fun serialize(encoder: Encoder, value: EditorialExtraValue) {
    when (value) {
      is EditorialExtraValue.Str -> encoder.encodeString(value.value)
      is EditorialExtraValue.LongVal -> encoder.encodeLong(value.value)
      is EditorialExtraValue.DoubleVal -> encoder.encodeDouble(value.value)
      is BoolVal -> encoder.encodeBoolean(value.value)
      is EditorialExtraValue.StrList -> encoder.encodeSerializableValue(
        ListSerializer(String.serializer()), value.value
      )

      is EditorialExtraValue.LongList -> encoder.encodeSerializableValue(
        ListSerializer(Long.serializer()), value.value
      )

      is EditorialExtraValue.DoubleList -> encoder.encodeSerializableValue(
        ListSerializer(Double.serializer()), value.value
      )

      is EditorialExtraValue.BoolList -> encoder.encodeSerializableValue(
        ListSerializer(Boolean.serializer()), value.value
      )
    }
  }

  override fun deserialize(decoder: Decoder): EditorialExtraValue {
    val jsonDecoder =
      decoder as? JsonDecoder ?: throw SerializationException("EditorialExtraValueSerializer requires JsonDecoder")
    return when (val element = jsonDecoder.decodeJsonElement()) {
      is JsonPrimitive -> when {
        element.isString -> EditorialExtraValue.Str(element.content)
        element.booleanOrNull != null -> BoolVal(element.boolean)
        element.longOrNull != null -> EditorialExtraValue.LongVal(element.long)
        element.doubleOrNull != null -> EditorialExtraValue.DoubleVal(element.double)
        else -> throw SerializationException("Unsupported editorial.extra: $element")
      }

      is JsonArray -> {
        if (element.isEmpty()) throw SerializationException("Empty editorial.extra array")
        val prims = element.map {
          it as? JsonPrimitive ?: throw SerializationException("editorial.extra array must hold primitives")
        }
        when {
          prims.all { it.isString } -> EditorialExtraValue.StrList(prims.map { it.content })
          prims.all { it.booleanOrNull != null } -> EditorialExtraValue.BoolList(prims.map { it.boolean })
          prims.all { it.longOrNull != null } -> EditorialExtraValue.LongList(prims.map { it.long })
          prims.all { it.doubleOrNull != null } -> EditorialExtraValue.DoubleList(prims.map { it.double })
          else -> throw SerializationException("editorial.extra array mixed types: $element")
        }
      }

      else -> throw SerializationException("Unsupported editorial.extra: $element")
    }
  }
}