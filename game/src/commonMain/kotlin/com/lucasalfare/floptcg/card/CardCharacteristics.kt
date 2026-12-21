package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.core.CardAttribute
import com.lucasalfare.floptcg.core.CardColor

data class CardCharacteristics(
  val colors: List<CardColor>,
  val types: List<String>?,
  val attributes: List<CardAttribute>?,
  val cost: Int?,
  val power: Int?,
  val life: Int?,
  val counter: Int?,
) {
  fun withOverride(override: PrintingOverride): CardCharacteristics = CardCharacteristics(
    colors = override.colors ?: colors,
    types = override.types ?: types,
    attributes = override.attributes ?: attributes,
    cost = override.cost ?: cost,
    power = override.power ?: power,
    life = override.life ?: life,
    counter = override.counter ?: counter,
  )
}