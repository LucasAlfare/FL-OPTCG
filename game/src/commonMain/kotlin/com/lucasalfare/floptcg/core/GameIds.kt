package com.lucasalfare.floptcg.core

class PlayerId private constructor(val value: String) {

  fun other(): PlayerId = if (this == PLAYER_ONE) PLAYER_TWO else PLAYER_ONE

  override fun equals(other: Any?): Boolean {
    if (this === other) return true
    if (other !is PlayerId) return false
    return value == other.value
  }

  override fun hashCode(): Int = value.hashCode()

  override fun toString(): String = "PlayerId($value)"

  companion object {
    val PLAYER_ONE: PlayerId = PlayerId("player-1")
    val PLAYER_TWO: PlayerId = PlayerId("player-2")

    val ALL: List<PlayerId> = listOf(PLAYER_ONE, PLAYER_TWO)
  }
}

@JvmInline
value class CardInstanceId(val value: Long)

@JvmInline
value class DonInstanceId(val value: Long)

@JvmInline
value class BattleId(val value: Long)

@JvmInline
value class DecisionId(val value: String)

@JvmInline
value class EventId(val value: Long)

@JvmInline
value class GameId(val value: String)