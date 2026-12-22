package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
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
    val cardAreaCount = mutableMapOf<CardInstanceId, Int>()
    val donLocationCount = mutableMapOf<DonInstanceId, Int>()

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

          val don = state.dons[donId]
          if (don != null) {
            if (don.owner != playerId) {
              violations += InvariantViolation(
                "DON_IN_FOREIGN_AREA",
                "DON $donId owned by ${don.owner} is in $area of player $playerId",
              )
            }
            if (area == GameArea.DON_DECK && don.state != null) {
              violations += InvariantViolation(
                "DON_DECK_HAS_STATE",
                "DON $donId in DON_DECK must have state=null",
              )
            }
            if (area == GameArea.COST_AREA && don.state == null) {
              violations += InvariantViolation(
                "COST_DON_MISSING_STATE",
                "DON $donId in COST_AREA must be ACTIVE or RESTED",
              )
            }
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

        val attachedDon = state.dons[donId]
        if (attachedDon != null && attachedDon.state != null) {
          violations += InvariantViolation(
            "ATTACHED_DON_HAS_STATE",
            "Attached DON $donId on card $cardId must have state=null",
          )
        }

        val hostLocation = state.players.entries.firstNotNullOfOrNull { (hostPlayer, ps) ->
          when {
            cardId in ps.leaderArea.cards -> hostPlayer to GameArea.LEADER_AREA
            cardId in ps.characterArea.cards -> hostPlayer to GameArea.CHARACTER_AREA
            cardId in ps.stageArea.cards -> hostPlayer to GameArea.STAGE_AREA
            cardId in ps.deck.cards -> hostPlayer to GameArea.DECK
            cardId in ps.hand.cards -> hostPlayer to GameArea.HAND
            cardId in ps.trash.cards -> hostPlayer to GameArea.TRASH
            cardId in ps.lifeArea.cards -> hostPlayer to GameArea.LIFE_AREA
            else -> null
          }
        }

        if (hostLocation == null || hostLocation.second !in DON_ATTACHABLE_HOST_AREAS) {
          violations += InvariantViolation(
            "DON_ATTACHED_TO_INVALID_HOST",
            "DON $donId attached to card $cardId outside Leader/Character areas",
          )
        } else if (attachedDon != null && (hostLocation.first != attachedDon.owner || card.controller != attachedDon.owner)) {
          violations += InvariantViolation(
            "DON_ATTACHED_TO_FOREIGN_HOST",
            "DON $donId must be attached to a Leader/Character controlled by its owner",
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