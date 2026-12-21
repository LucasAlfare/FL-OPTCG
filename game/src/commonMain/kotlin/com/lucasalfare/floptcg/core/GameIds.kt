package com.lucasalfare.floptcg.core

import kotlin.jvm.JvmInline

@JvmInline
value class PlayerId(val value: Int)

@JvmInline
value class CardInstanceId(val value: Long)

@JvmInline
value class DonInstanceId(val value: Long)

@JvmInline
value class BattleId(val value: Long)

@JvmInline
value class DecisionId(val value: Long)

@JvmInline
value class EventId(val value: Long)

@JvmInline
value class GameId(val value: Long)