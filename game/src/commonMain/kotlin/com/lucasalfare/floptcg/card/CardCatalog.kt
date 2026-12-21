package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.fcl.model.EditorialPrinting

data class CardPrinting(
  val program: CardProgram,
  val printingId: String,
  val editorialPrinting: EditorialPrinting,
  val characteristics: CardCharacteristics,
)

class CardCatalog(
  private val programs: Map<String, CardProgram>,
) {
  fun find(number: String): CardProgram? = programs[number]

  fun findPrinting(number: String, printingId: String?): CardPrinting? {
    val program = programs[number] ?: return null
    val resolvedId = printingId ?: program.defaultPrintingId ?: return null
    val editorial = program.document.editorial.printings
      .firstOrNull { it.artId == resolvedId } ?: return null
    return CardPrinting(
      program = program,
      printingId = resolvedId,
      editorialPrinting = editorial,
      characteristics = program.characteristicsFor(resolvedId),
    )
  }

  fun characteristicsFor(number: String, printingId: String?): CardCharacteristics? {
    val program = programs[number] ?: return null
    val resolvedId = printingId ?: program.defaultPrintingId
    if (resolvedId != null &&
      program.document.editorial.printings.none { it.artId == resolvedId }
    ) return null
    return program.characteristicsFor(resolvedId)
  }

  fun numbers(): Set<String> = programs.keys
}