package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.fcl.model.Ability
import com.lucasalfare.floptcg.fcl.model.CardDocument

data class CardProgram(
  val document: CardDocument,
) {
  val number: String get() = document.card.number
  val name: String get() = document.card.name
  val definition: CardDefinition get() = document.card
  val abilities: List<Ability> get() = document.abilities
  val defaultPrintingId: String? get() = document.card.defaultPrintingId

  fun characteristicsFor(printingId: String?): CardCharacteristics =
    document.card.characteristicsFor(printingId)
}