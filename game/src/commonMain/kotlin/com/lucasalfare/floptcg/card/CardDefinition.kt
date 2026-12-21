package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.core.CardAttribute
import com.lucasalfare.floptcg.core.CardCategory
import com.lucasalfare.floptcg.core.CardColor
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CardDefinition(
  val number: String,
  val name: String,
  val category: CardCategory,
  val colors: List<CardColor>,
  val types: List<String>? = null,
  val attributes: List<CardAttribute>? = null,
  val cost: Int? = null,
  val power: Int? = null,
  val life: Int? = null,
  val counter: Int? = null,
  @SerialName("default_printing_id") val defaultPrintingId: String? = null,
  @SerialName("printing_overrides") val printingOverrides: List<PrintingOverride> = emptyList(),
) {
  fun characteristicsFor(printingId: String?): CardCharacteristics {
    val base = CardCharacteristics(
      colors = colors,
      types = types,
      attributes = attributes,
      cost = cost,
      power = power,
      life = life,
      counter = counter,
    )
    if (printingId == null) return base
    val override = printingOverrides.firstOrNull { it.printingId == printingId } ?: return base
    return base.withOverride(override)
  }
}