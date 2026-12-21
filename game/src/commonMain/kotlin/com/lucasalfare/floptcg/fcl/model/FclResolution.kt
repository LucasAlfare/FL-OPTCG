package com.lucasalfare.floptcg.fcl.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

enum class ResolutionStepKind {
  SELECT, REMAINDER, OPERATION, IF, THEN, IF_YOU_DO, OPTIONAL, CHOOSE_MODE, SIMULTANEOUS, REPEAT,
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
  val areas: List<Reference>? = null,
  val filter: Condition? = null,
  val quantity: Quantity? = null,
  val chooser: Reference? = null,
  val information: Information? = null,
  @SerialName("information_step") val informationStep: String? = null,
  @SerialName("order_chooser") val orderChooser: Reference? = null,
  // REMAINDER
  @SerialName("look_step") val lookStep: String? = null,
  val excluding: List<String>? = null,
  // OPERATION
  val operation: OperationKind? = null,
  val subject: Reference? = null,
  val recipient: Reference? = null,
  val player: Reference? = null,
  val selection: String? = null,
  @SerialName("source_area") val sourceArea: FclArea? = null,
  @SerialName("destination_area") val destinationArea: FclArea? = null,
  val face: FclFace? = null,
  val state: FclState? = null,
  val position: FclPosition? = null,
  @SerialName("source_state") val sourceState: FclState? = null,
  @SerialName("arrival_state") val arrivalState: FclState? = null,
  val recipients: List<Reference>? = null,
  val area: FclArea? = null,
  val operator: ModifyOperator? = null,
  val value: Value? = null,
  val duration: Duration? = null,
  val property: CharacteristicProperty? = null,
  @SerialName("keyword_effect") val keywordEffect: KeywordEffectKind? = null,
  val outcome: GameOutcome? = null,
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