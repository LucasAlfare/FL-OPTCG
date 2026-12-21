package com.lucasalfare.floptcg.fcl.model

import com.lucasalfare.floptcg.card.CardDefinition
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CardDocument(
  val format: String,
  @SerialName("language_version") val languageVersion: String,
  val card: CardDefinition,
  val source: Source,
  val translation: Translation,
  val editorial: Editorial = Editorial(),
  val abilities: List<Ability> = emptyList(),
)