package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ResolutionStepKind {
  SELECT, REMAINDER, OPERATION, IF, THEN, IF_YOU_DO, OPTIONAL,
  CHOOSE_MODE, SIMULTANEOUS, REPEAT,
}

@Serializable
data class ChooseModeOption(
  val id: String,
  val steps: List<ResolutionStep>,
)

@Serializable
data class ResolutionStep(
  val id: String,
  val kind: ResolutionStepKind,
  // SELECT
  @SerialName("object") val objectKind: CardObjectKind? = null,
  val areas: List<FclArea>? = null,
  val filter: Condition? = null,
  val quantity: Quantity? = null,
  val chooser: PlayerRole? = null,
  val information: Information? = null,
  @SerialName("information_step") val informationStep: String? = null,
  @SerialName("order_chooser") val orderChooser: PlayerRole? = null,
  // REMAINDER
  @SerialName("look_step") val lookStep: String? = null,
  val excluding: List<String>? = null,
  // OPERATION
  val operation: Operation? = null,
  // IF
  val condition: Condition? = null,
  val branch: List<ResolutionStep>? = null,
  // THEN / SIMULTANEOUS / OPTIONAL / REPEAT / IF_YOU_DO
  val steps: List<ResolutionStep>? = null,
  // IF_YOU_DO
  @SerialName("depends_on") val dependsOn: String? = null,
  // CHOOSE_MODE
  val options: List<ChooseModeOption>? = null,
)