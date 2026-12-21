package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.BattleId
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.EventId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.fcl.model.Condition
import com.lucasalfare.floptcg.fcl.model.EffectCategory

sealed class ResolvedDuration {
  data class ThisTurn(val turnNumber: Int) : ResolvedDuration()
  data class UntilEndOfTurn(val turnNumber: Int) : ResolvedDuration()
  data class UntilEndOfEndPhase(val turnNumber: Int) : ResolvedDuration()
  data class ThisBattle(val battleId: BattleId) : ResolvedDuration()
  data class UntilStartOfNextTurn(val targetPlayer: PlayerId, val creationTurn: Int) : ResolvedDuration()
  data class UntilEndOfNextTurn(val targetPlayer: PlayerId, val creationTurn: Int) : ResolvedDuration()
  data class WhileValid(val condition: Condition) : ResolvedDuration()
  object Permanent : ResolvedDuration()
}

data class ActiveEffectInstance(
  val cardNumber: String,
  val abilityId: String,
  val effectId: String,
  val source: CardInstanceId,
  val ownerAtCreation: PlayerId,
  val controllerAtCreation: PlayerId,
  val createdAtEventId: EventId,
  val duration: ResolvedDuration,
  val validWhen: Condition? = null,
  val origin: EffectCategory,
)