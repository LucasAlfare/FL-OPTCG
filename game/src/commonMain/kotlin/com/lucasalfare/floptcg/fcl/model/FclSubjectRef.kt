package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

@Serializable(with = SubjectOrIdSerializer::class)
data class SubjectOrId(
  val reference: Reference? = null,
  val id: String? = null,
)

object SubjectOrIdSerializer : KSerializer<SubjectOrId> {
  override val descriptor: SerialDescriptor =
    buildClassSerialDescriptor("com.lucasalfare.floptcg.fcl.model.SubjectOrId")

  override fun serialize(encoder: Encoder, value: SubjectOrId) {
    throw SerializationException("SubjectOrId serialization not supported")
  }

  override fun deserialize(decoder: Decoder): SubjectOrId {
    val jsonDecoder =
      decoder as? JsonDecoder ?: throw SerializationException("SubjectOrIdSerializer requires JsonDecoder")
    return when (val element = jsonDecoder.decodeJsonElement()) {
      is JsonPrimitive -> {
        if (!element.isString) throw SerializationException("Subject string expected, got $element")
        SubjectOrId(id = element.content)
      }

      is JsonObject -> SubjectOrId(
        reference = Json.decodeFromJsonElement(Reference.serializer(), element)
      )

      else -> throw SerializationException("Unsupported subject: $element")
    }
  }
}