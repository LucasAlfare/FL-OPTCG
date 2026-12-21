package com.lucasalfare.floptcg.event

import com.lucasalfare.floptcg.core.EventId

data class EventIdentity(val eventId: EventId, val sequence: Long)

class GameEventSequence(initial: Long = 0L) {
  private var next: Long = initial

  fun allocate(): EventIdentity {
    val value = next
    next += 1
    return EventIdentity(EventId(value), value)
  }

  fun peek(): Long = next
}