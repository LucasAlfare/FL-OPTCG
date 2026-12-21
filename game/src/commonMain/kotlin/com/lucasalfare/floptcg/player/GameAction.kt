package com.lucasalfare.floptcg.player

import com.lucasalfare.floptcg.core.CardInstanceId

sealed class GameAction {
  data class PlayCard(val cardId: CardInstanceId) : GameAction()
  data class ActivateEvent(val cardId: CardInstanceId) : GameAction()
  data class ActivateAbility(val cardId: CardInstanceId, val abilityId: String) : GameAction()
  data class GiveDon(val targetCardId: CardInstanceId, val quantity: Int) : GameAction()
  data class DeclareAttack(val attackerId: CardInstanceId, val targetId: CardInstanceId) : GameAction()
  object EndMainPhase : GameAction()
  object Concede : GameAction()
}