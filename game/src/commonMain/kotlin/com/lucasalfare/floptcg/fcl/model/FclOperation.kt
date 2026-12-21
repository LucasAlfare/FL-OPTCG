package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

enum class OperationKind {
  DRAW, TRASH_HAND, TRASH_DECK, KO_CHARACTER, MOVE_CARD, REST, SET_ACTIVE, GIVE_DON, ADD_DON, DON_MINUS, PLAY_CARD, REVEAL, LOOK, SHUFFLE_DECK, MODIFY_POWER, SET_BASE_POWER, MODIFY_COST, SET_BASE_COST, MODIFY_CHARACTERISTIC, GRANT_KEYWORD_EFFECT, DEAL_LEADER_DAMAGE, MOVE_LIFE_CARD, POSITION_CARD, RETURN_CARD, END_GAME, PREVENT_ATTACK,
}

enum class ModifyOperator { ADD, SUBTRACT, SET, REMOVE }
enum class CharacteristicProperty { NAME, TYPE, ATTRIBUTE }
enum class GameOutcome { WIN, LOSE }

@Serializable(with = KeywordEffectKindSerializer::class)
enum class KeywordEffectKind { RUSH, DOUBLE_ATTACK, BANISH, BLOCKER, TRIGGER, RUSH_CHARACTER, UNBLOCKABLE }

object KeywordEffectKindSerializer : KSerializer<KeywordEffectKind> {
  override val descriptor: SerialDescriptor =
    PrimitiveSerialDescriptor("com.lucasalfare.floptcg.fcl.model.KeywordEffectKind", PrimitiveKind.STRING)

  override fun serialize(encoder: Encoder, value: KeywordEffectKind) = encoder.encodeString(value.name)
  override fun deserialize(decoder: Decoder): KeywordEffectKind {
    val name = decoder.decodeString()
    return KeywordEffectKind.entries.firstOrNull { it.name == name }
      ?: throw SerializationException("Unknown KeywordEffectKind: '$name'")
  }
}

enum class DurationKind {
  THIS_TURN, UNTIL_END_OF_TURN, UNTIL_END_OF_END_PHASE, THIS_BATTLE, UNTIL_START_OF_NEXT_TURN, UNTIL_END_OF_NEXT_TURN, WHILE_VALID, PERMANENT,
}

@Serializable
data class Duration(
  val kind: DurationKind,
  val player: Reference? = null,
  val condition: Condition? = null,
)