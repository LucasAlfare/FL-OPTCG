package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ContinuousKind {
  MODIFY_POWER, SET_BASE_POWER, MODIFY_COST, SET_BASE_COST, MODIFY_CHARACTERISTIC, GRANT_KEYWORD_EFFECT, REMOVE_KEYWORD_EFFECT, GRANT_ATTACK_TARGET_PERMISSION, RESTRICT_ATTACK_TARGETS, PREVENT_ATTACK, PREVENT_BATTLE_KO, RESTRICT_KEYWORD_EFFECT_ACTIVATION,
}

@Serializable
data class ContinuousScope(
  @SerialName("object") val objectKind: CardObjectKind,
  val areas: List<Reference>,
  val player: Reference? = null,
  val filter: Condition? = null,
  val states: List<FclState>? = null,
)

@Serializable
data class ContinuousEffect(
  val kind: ContinuousKind,
  val subject: Reference? = null,
  val scope: ContinuousScope? = null,
  val duration: Duration? = null,
  val operator: ModifyOperator? = null,
  val value: Value? = null,
  val property: CharacteristicProperty? = null,
  @SerialName("keyword_effect") val keywordEffect: KeywordEffectKind? = null,
  @SerialName("target_scope") val targetScope: ContinuousScope? = null,
  @SerialName("allowed_targets") val allowedTargets: ContinuousScope? = null,
  val player: Reference? = null,
  @SerialName("attacker_condition") val attackerCondition: Condition? = null,
  @SerialName("attacking_player") val attackingPlayer: Reference? = null,
)