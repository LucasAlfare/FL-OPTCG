package com.lucasalfare.floptcg.core

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

enum class CardCategory { LEADER, CHARACTER, EVENT, STAGE, DON }

@Serializable(with = CardColorSerializer::class)
enum class CardColor { RED, GREEN, BLUE, PURPLE, BLACK, YELLOW }

object CardColorSerializer : KSerializer<CardColor> {
  override val descriptor: SerialDescriptor =
    PrimitiveSerialDescriptor("com.lucasalfare.floptcg.core.CardColor", PrimitiveKind.STRING)
  override fun serialize(encoder: Encoder, value: CardColor) = encoder.encodeString(value.name)
  override fun deserialize(decoder: Decoder): CardColor {
    val name = decoder.decodeString()
    return CardColor.entries.firstOrNull { it.name == name }
      ?: throw SerializationException("Unknown CardColor: '$name'")
  }
}

@Serializable(with = CardAttributeSerializer::class)
enum class CardAttribute { SLASH, STRIKE, RANGED, SPECIAL, WISDOM, QUESTION_MARK }

object CardAttributeSerializer : KSerializer<CardAttribute> {
  override val descriptor: SerialDescriptor =
    PrimitiveSerialDescriptor("com.lucasalfare.floptcg.core.CardAttribute", PrimitiveKind.STRING)
  override fun serialize(encoder: Encoder, value: CardAttribute) = encoder.encodeString(value.name)
  override fun deserialize(decoder: Decoder): CardAttribute {
    val name = decoder.decodeString()
    return CardAttribute.entries.firstOrNull { it.name == name }
      ?: throw SerializationException("Unknown CardAttribute: '$name'")
  }
}

enum class GameArea {
  DECK, DON_DECK, HAND, TRASH, LEADER_AREA, CHARACTER_AREA, STAGE_AREA, COST_AREA, LIFE_AREA,
}

enum class CardState { ACTIVE, RESTED }
enum class CardFace { FACE_UP, FACE_DOWN }
enum class CardPosition { TOP, BOTTOM, NORMAL }
enum class GamePhase { REFRESH, DRAW, DON, MAIN, END }
enum class TurnRole { TURN_PLAYER, NON_TURN_PLAYER }
enum class GameResult { WIN, LOSE, NO_WINNER }
enum class SessionStatus { ONGOING, FINISHED }