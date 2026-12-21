package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.GameArea

internal val FIELD_AREAS: Set<GameArea> = setOf(
  GameArea.LEADER_AREA, GameArea.CHARACTER_AREA, GameArea.STAGE_AREA, GameArea.COST_AREA,
)
internal val DON_AREAS: Set<GameArea> = setOf(GameArea.DON_DECK, GameArea.COST_AREA)
internal val CARD_ONLY_AREAS: Set<GameArea> = setOf(
  GameArea.DECK, GameArea.HAND, GameArea.TRASH, GameArea.LIFE_AREA,
  GameArea.LEADER_AREA, GameArea.CHARACTER_AREA, GameArea.STAGE_AREA,
)
internal val NEW_INSTANCE_SOURCE_AREAS: Set<GameArea> = setOf(
  GameArea.CHARACTER_AREA, GameArea.STAGE_AREA,
)
internal val DON_ATTACHABLE_HOST_AREAS: Set<GameArea> = setOf(
  GameArea.LEADER_AREA, GameArea.CHARACTER_AREA,
)

internal fun forEachArea(playerState: PlayerState, block: (GameArea, AreaState) -> Unit) {
  block(GameArea.DECK, playerState.deck)
  block(GameArea.DON_DECK, playerState.donDeck)
  block(GameArea.HAND, playerState.hand)
  block(GameArea.TRASH, playerState.trash)
  block(GameArea.LEADER_AREA, playerState.leaderArea)
  block(GameArea.CHARACTER_AREA, playerState.characterArea)
  block(GameArea.STAGE_AREA, playerState.stageArea)
  block(GameArea.COST_AREA, playerState.costArea)
  block(GameArea.LIFE_AREA, playerState.lifeArea)
}

internal fun getArea(playerState: PlayerState, area: GameArea): AreaState = when (area) {
  GameArea.DECK -> playerState.deck
  GameArea.DON_DECK -> playerState.donDeck
  GameArea.HAND -> playerState.hand
  GameArea.TRASH -> playerState.trash
  GameArea.LEADER_AREA -> playerState.leaderArea
  GameArea.CHARACTER_AREA -> playerState.characterArea
  GameArea.STAGE_AREA -> playerState.stageArea
  GameArea.COST_AREA -> playerState.costArea
  GameArea.LIFE_AREA -> playerState.lifeArea
}

internal fun setArea(playerState: PlayerState, area: GameArea, newArea: AreaState): PlayerState = when (area) {
  GameArea.DECK -> playerState.copy(deck = newArea)
  GameArea.DON_DECK -> playerState.copy(donDeck = newArea)
  GameArea.HAND -> playerState.copy(hand = newArea)
  GameArea.TRASH -> playerState.copy(trash = newArea)
  GameArea.LEADER_AREA -> playerState.copy(leaderArea = newArea)
  GameArea.CHARACTER_AREA -> playerState.copy(characterArea = newArea)
  GameArea.STAGE_AREA -> playerState.copy(stageArea = newArea)
  GameArea.COST_AREA -> playerState.copy(costArea = newArea)
  GameArea.LIFE_AREA -> playerState.copy(lifeArea = newArea)
}

object GameStateInvariant {
  fun check(state: GameState): List<InvariantViolation> {
    val violations = mutableListOf<InvariantViolation>()
    val cardAreaCount = mutableMapOf<com.lucasalfare.floptcg.core.CardInstanceId, Int>()
    val donLocationCount = mutableMapOf<com.lucasalfare.floptcg.core.DonInstanceId, Int>()

    for ((playerId, ps) in state.players) {
      forEachArea(ps) { area, areaState ->
        areaState.cards.forEach { cardId ->
          cardAreaCount.merge(cardId, 1, Int::plus)
          if (cardId !in state.cards) {
            violations += InvariantViolation(
              "UNKNOWN_CARD_REFERENCED",
              "Card $cardId referenced in $area of player $playerId but missing from cards registry",
            )
          }
          if (area in DON_AREAS) {
            violations += InvariantViolation(
              "CARD_IN_DON_AREA",
              "Card $cardId in DON area $area of player $playerId",
            )
          }
        }
        areaState.dons.forEach { donId ->
          donLocationCount.merge(donId, 1, Int::plus)
          if (donId !in state.dons) {
            violations += InvariantViolation(
              "UNKNOWN_DON_REFERENCED",
              "DON $donId referenced in $area of player $playerId but missing from dons registry",
            )
          }
          if (area in CARD_ONLY_AREAS) {
            violations += InvariantViolation(
              "DON_IN_CARD_AREA",
              "DON $donId in card area $area of player $playerId",
            )
          }
        }
      }
      if (ps.leaderArea.cards.size > 1) {
        violations += InvariantViolation(
          "LEADER_CARDINALITY",
          "Player $playerId has ${ps.leaderArea.cards.size} cards in LEADER_AREA (max 1)",
        )
      }
      if (ps.stageArea.cards.size > 1) {
        violations += InvariantViolation(
          "STAGE_CARDINALITY",
          "Player $playerId has ${ps.stageArea.cards.size} cards in STAGE_AREA (max 1)",
        )
      }
    }

    for ((cardId, card) in state.cards) {
      val count = cardAreaCount[cardId] ?: 0
      if (count > 1) {
        violations += InvariantViolation(
          "CARD_IN_MULTIPLE_AREAS",
          "Card $cardId appears in $count areas",
        )
      }
      for (donId in card.attachedDon) {
        donLocationCount.merge(donId, 1, Int::plus)
        if (donId !in state.dons) {
          violations += InvariantViolation(
            "UNKNOWN_DON_REFERENCED",
            "DON $donId listed in attachedDon of card $cardId but missing from dons registry",
          )
        }
        val hostArea = state.players.values.firstNotNullOfOrNull { ps ->
          if (cardId in getArea(ps, GameArea.LEADER_AREA).cards) GameArea.LEADER_AREA
          else if (cardId in getArea(ps, GameArea.CHARACTER_AREA).cards) GameArea.CHARACTER_AREA
          else if (cardId in getArea(ps, GameArea.STAGE_AREA).cards) GameArea.STAGE_AREA
          else if (cardId in getArea(ps, GameArea.DECK).cards) GameArea.DECK
          else if (cardId in getArea(ps, GameArea.HAND).cards) GameArea.HAND
          else if (cardId in getArea(ps, GameArea.TRASH).cards) GameArea.TRASH
          else if (cardId in getArea(ps, GameArea.LIFE_AREA).cards) GameArea.LIFE_AREA
          else null
        }
        if (hostArea != null && hostArea !in DON_ATTACHABLE_HOST_AREAS) {
          violations += InvariantViolation(
            "DON_ATTACHED_TO_INVALID_HOST",
            "DON $donId attached to card $cardId in $hostArea; only LEADER_AREA/CHARACTER_AREA allowed",
          )
        }
      }
    }

    for ((donId, _) in state.dons) {
      val count = donLocationCount[donId] ?: 0
      if (count > 1) {
        violations += InvariantViolation(
          "DON_IN_MULTIPLE_LOCATIONS",
          "DON $donId appears in $count locations",
        )
      }
      if (count == 0) {
        violations += InvariantViolation(
          "UNKNOWN_DON_REFERENCED",
          "DON $donId in registry but not placed in any area or attachment",
        )
      }
    }

    return violations
  }
}