package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class EventActivationWindow { MAIN, COUNTER, TRIGGER }

@Serializable
data class EventActivation(
  val window: EventActivationWindow,
)

@Serializable
data class Ability(
  val id: String,
  @SerialName("source_text") val sourceText: String,
  val status: TranslationStatus,
  @SerialName("source_refs") val sourceRefs: List<String>? = null,
  @SerialName("keyword_effects") val keywordEffects: List<KeywordEffectKind>? = null,
  @SerialName("event_activation") val eventActivation: EventActivation? = null,
  @SerialName("additional_names") val additionalNames: List<String>? = null,
  val effects: List<Effect> = emptyList(),
)