package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class EffectCategory { AUTO, ACTIVATE, PERMANENT, REPLACEMENT }

enum class EffectForm { ONE_SHOT, CONTINUOUS }

enum class AutoTiming {
  ON_PLAY, ON_KO, WHEN_ATTACKING, ON_OPPONENT_ATTACK, ON_BLOCK, TRIGGER, START_OF_GAME, START_OF_TURN, START_OF_MAIN_PHASE, END_OF_YOUR_TURN, END_OF_OPPONENT_TURN, AFTER_EVENT_CARD_RESOLUTION, ON_OPPONENT_CHARACTER_KO,
}

enum class ActivateWindow { MAIN_PHASE, EVENT_CARD_RESOLUTION }

enum class UsageLimitKind { ONCE_PER_TURN }

@Serializable
data class UsageLimit(
  val kind: UsageLimitKind,
)

@Serializable
data class Effect(
  val id: String,
  val category: EffectCategory,
  val timing: AutoTiming? = null,
  @SerialName("activation_window") val activationWindow: ActivateWindow? = null,
  @SerialName("effect_form") val effectForm: EffectForm? = null,
  val resolution: List<ResolutionStep>? = null,
  val continuous: ContinuousEffect? = null,
  val replacement: Replacement? = null,
  @SerialName("activation_conditions") val activationConditions: Condition? = null,
  @SerialName("activation_costs") val activationCosts: List<Payment>? = null,
  @SerialName("usage_limit") val usageLimit: UsageLimit? = null,
  @SerialName("valid_when") val validWhen: Condition? = null,
)