package com.lucasalfare.floptcg.fcl.model

enum class TranslationStatus {
  SUPPORTED, BLOCKED_NORMATIVE, BLOCKED_CAPABILITY, INVALID_SOURCE, NON_GAME_TEXT,
}

enum class ReferenceKind {
  CR, FAQ, ERRATA, OFFICIAL_CARD_TEXT,
}

enum class BlockerScope {
  CARD, ABILITY, EFFECT,
}

enum class ThumbnailRole {
  SAMPLE, CUSTOM, FINAL,
}