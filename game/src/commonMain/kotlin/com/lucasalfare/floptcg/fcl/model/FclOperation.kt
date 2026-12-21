package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class OperationKind {
  DRAW, TRASH_HAND, TRASH_DECK, KO_CHARACTER, MOVE_CARD, REST, SET_ACTIVE,
  GIVE_DON, ADD_DON, DON_MINUS, PLAY_CARD, REVEAL, LOOK, SHUFFLE_DECK,
  MODIFY_POWER, SET_BASE_POWER, MODIFY_COST, SET_BASE_COST,
  MODIFY_CHARACTERISTIC, GRANT_KEYWORD_EFFECT, DEAL_LEADER_DAMAGE,
  MOVE_LIFE_CARD, POSITION_CARD, RETURN_CARD, END_GAME, PREVENT_ATTACK,
}

enum class ModifyOperator { ADD, SUBTRACT, SET, REMOVE }

enum class CharacteristicProperty { NAME, TYPE, ATTRIBUTE }

enum class GameOutcome { WIN, LOSE }

enum class KeywordEffectKind {
  RUSH, DOUBLE_ATTACK, BANISH, BLOCKER, TRIGGER, RUSH_CHARACTER, UNBLOCKABLE,
}

enum class DurationKind {
  THIS_TURN,
  UNTIL_END_OF_TURN,
  UNTIL_END_OF_END_PHASE,
  THIS_BATTLE,
  UNTIL_START_OF_NEXT_TURN,
  UNTIL_END_OF_NEXT_TURN,
  WHILE_VALID,
  PERMANENT,
}

@Serializable
data class Duration(
  val kind: DurationKind,
  val player: PlayerRole? = null,
  val condition: Condition? = null,
)

@Serializable
data class Operation(
  val kind: OperationKind,
  val subject: Reference? = null,
  val recipient: Reference? = null,
  val player: PlayerRole? = null,
  val quantity: Quantity? = null,
  @SerialName("source_area") val sourceArea: FclArea? = null,
  @SerialName("destination_area") val destinationArea: FclArea? = null,
  val face: FclFace? = null,
  val state: FclState? = null,
  val position: FclPosition? = null,
  @SerialName("order_chooser") val orderChooser: PlayerRole? = null,
  @SerialName("source_state") val sourceState: FclState? = null,
  @SerialName("arrival_state") val arrivalState: FclState? = null,
  @SerialName("look_step") val lookStep: String? = null,
  val recipients: List<PlayerRole>? = null,
  val area: FclArea? = null,
  val operator: ModifyOperator? = null,
  val value: Value? = null,
  val duration: Duration? = null,
  val property: CharacteristicProperty? = null,
  @SerialName("keyword_effect") val keywordEffect: KeywordEffectKind? = null,
  val outcome: GameOutcome? = null,
)