package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ReplacementPoint { BEFORE_PROCESSING, DURING_PROCESSING }

enum class ReplacementProcedure {
  ACTIVATION_COST_PAYMENT,
  LEADER_DAMAGE_PROCESSING,
  CHARACTER_KO_PROCESSING,
  EFFECT_REMOVAL_FROM_FIELD,
  ORDINARY_CARD_MOVEMENT,
}

enum class ReplacedPart {
  ACTIVATION_COST_PAYMENT,
  LEADER_DAMAGE,
  LIFE_TO_HAND_DURING_DAMAGE,
  CHARACTER_KO,
  FIELD_REMOVAL_BY_EFFECT,
  ORDINARY_CARD_MOVEMENT,
}

@Serializable
data class ReplacementTarget(
  val procedure: ReplacementProcedure,
  @SerialName("rule_ref") val ruleRef: String,
  val subject: Reference,
)

@Serializable
data class ReplacementApplication(
  val chooser: PlayerRole,
)

@Serializable
data class Replacement(
  val target: ReplacementTarget,
  val point: ReplacementPoint,
  @SerialName("replaced_part") val replacedPart: ReplacedPart,
  val application: ReplacementApplication,
  val costs: List<Payment>,
  val procedure: List<ResolutionStep>,
  @SerialName("available_when") val availableWhen: Condition? = null,
  val duration: Duration? = null,
)