package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.core.CardCategory
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.state.GameState

class CardPropertiesProvider(private val catalog: CardCatalog) {

  fun snapshot(
    instanceId: CardInstanceId,
    state: GameState,
    context: CharacteristicContext,
  ): EffectiveCardProperties? {
    val instance = state.cards[instanceId] ?: return null
    val program = catalog.find(instance.number) ?: return null
    val definition = program.definition
    val chars = definition.characteristicsFor(instance.printingId)

    val effectiveNames = buildSet {
      add(definition.name)
      for (ability in program.abilities) {
        ability.additionalNames?.let { addAll(it) }
      }
    }

    val colors = chars.colors.toSet()
    val types = chars.types?.toSet() ?: emptySet()
    val attributes = chars.attributes?.toSet() ?: emptySet()

    val basePower = chars.power
    val baseCost = chars.cost
    val donGiven = instance.attachedDon.size

    val isControllerTurn = instance.controller == context.turnPlayer
    val grantsDonBonus =
      definition.category == CardCategory.LEADER ||
              definition.category == CardCategory.CHARACTER

    val effectivePower =
      if (basePower != null && isControllerTurn && grantsDonBonus) {
        basePower + donGiven * 1000
      } else {
        basePower
      }

    val effectiveCost = baseCost?.let { if (it < 0) 0 else it }

    val printedKeywordEffects = buildSet {
      for (ability in program.abilities) {
        ability.keywordEffects?.let { addAll(it) }
      }
    }

    return EffectiveCardProperties(
      instanceId = instanceId,
      number = instance.number,
      printingId = instance.printingId,
      category = definition.category,
      effectiveNames = effectiveNames,
      colors = colors,
      types = types,
      attributes = attributes,
      basePower = basePower,
      effectivePower = effectivePower,
      baseCost = baseCost,
      effectiveCost = effectiveCost,
      life = chars.life,
      counter = chars.counter,
      state = instance.state,
      area = findArea(state, instanceId),
      owner = instance.owner,
      controller = instance.controller,
      donGiven = donGiven,
      printedKeywordEffects = printedKeywordEffects,
    )
  }

  private fun findArea(state: GameState, cardId: CardInstanceId): GameArea? {
    for ((_, ps) in state.players) {
      if (cardId in ps.deck.cards) return GameArea.DECK
      if (cardId in ps.hand.cards) return GameArea.HAND
      if (cardId in ps.trash.cards) return GameArea.TRASH
      if (cardId in ps.leaderArea.cards) return GameArea.LEADER_AREA
      if (cardId in ps.characterArea.cards) return GameArea.CHARACTER_AREA
      if (cardId in ps.stageArea.cards) return GameArea.STAGE_AREA
      if (cardId in ps.lifeArea.cards) return GameArea.LIFE_AREA
    }
    return null
  }
}