package com.lucasalfare.floptcg.core

enum class CardCategory {
  LEADER, CHARACTER, EVENT, STAGE, DON
}

enum class CardColor {
  RED, GREEN, BLUE, PURPLE, BLACK, YELLOW
}

enum class CardAttribute {
  SLASH, STRIKE, RANGED, SPECIAL, WISDOM, QUESTION_MARK
}

enum class CardArea {
  DECK, DON_DECK, HAND, TRASH, LEADER_AREA, CHARACTER_AREA, STAGE_AREA, COST_AREA, LIFE_AREA
}

enum class CardState {
  ACTIVE, RESTED
}

enum class CardFace {
  FACE_UP, FACE_DOWN
}

enum class CardPosition {
  TOP, BOTTOM, NORMAL
}

enum class TurnPhase {
  REFRESH, DRAW, DON, MAIN, END
}

enum class TurnRole {
  TURN_PLAYER, NON_TURN_PLAYER
}

enum class GameResult {
  WIN, LOSE, NO_WINNER
}

enum class SessionStatus {
  NOT_STARTED, IN_PROGRESS, WAITING_FOR_DECISION, FINISHED
}