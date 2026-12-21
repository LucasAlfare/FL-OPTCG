package com.lucasalfare.floptcg.event

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId

sealed class GameEvent {
  abstract val context: GameEventContext
}

data class GameStarted(override val context: GameEventContext) : GameEvent()

data class TurnStarted(override val context: GameEventContext) : GameEvent()

data class PhaseStarted(override val context: GameEventContext) : GameEvent()

data class TurnEnded(override val context: GameEventContext) : GameEvent()

data class CardDrawn(
  override val context: GameEventContext,
  val player: PlayerId,
  val card: CardInstanceId,
) : GameEvent()

data class CardMoved(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val from: AreaLocation,
  val to: AreaLocation,
) : GameEvent()

data class CardEnteredPlay(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val area: GameArea,
  val player: PlayerId,
) : GameEvent()

data class CardLeftPlay(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val fromArea: GameArea,
  val player: PlayerId,
) : GameEvent()

data class CardPlayed(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class DonAttached(
  override val context: GameEventContext,
  val don: DonInstanceId,
  val target: CardInstanceId,
) : GameEvent()

data class DonRemoved(
  override val context: GameEventContext,
  val don: DonInstanceId,
  val target: CardInstanceId,
) : GameEvent()

data class DonReturned(
  override val context: GameEventContext,
  val don: DonInstanceId,
  val player: PlayerId,
) : GameEvent()

data class AttackDeclared(
  override val context: GameEventContext,
  val attacker: CardInstanceId,
  val target: CardInstanceId,
  val attackerController: PlayerId,
) : GameEvent()

data class AttackReceived(
  override val context: GameEventContext,
  val target: CardInstanceId,
  val attacker: CardInstanceId,
  val targetController: PlayerId,
) : GameEvent()

data class BlockerActivated(
  override val context: GameEventContext,
  val blocker: CardInstanceId,
  val blockerController: PlayerId,
) : GameEvent()

data class BattleEnded(
  override val context: GameEventContext,
  val attacker: CardInstanceId,
  val target: CardInstanceId,
) : GameEvent()

data class CharacterKo(
  override val context: GameEventContext,
  val victim: CardInstanceId,
  val victimControllerAtEvent: PlayerId,
  val victimOpponentAtEvent: PlayerId,
) : GameEvent()

data class LeaderDamaged(
  override val context: GameEventContext,
  val leader: CardInstanceId,
  val player: PlayerId,
  val damage: Int,
) : GameEvent()

data class LifeMovedToHand(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class LifeMovedToTrash(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class TriggerAccepted(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class TriggerDeclined(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class TriggerResolved(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class EventActivated(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class EventResolved(
  override val context: GameEventContext,
  val card: CardInstanceId,
  val player: PlayerId,
) : GameEvent()

data class AbilityActivated(
  override val context: GameEventContext,
  val source: CardInstanceId,
  val abilityId: String,
  val player: PlayerId,
) : GameEvent()

data class GameEnded(
  override val context: GameEventContext,
  val winner: PlayerId?,
  val loser: PlayerId?,
) : GameEvent()

data class Concession(
  override val context: GameEventContext,
  val conceding: PlayerId,
) : GameEvent()