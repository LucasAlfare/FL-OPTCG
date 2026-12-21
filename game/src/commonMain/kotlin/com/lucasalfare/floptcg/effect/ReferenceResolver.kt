package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.fcl.model.*
import com.lucasalfare.floptcg.state.AreaState
import com.lucasalfare.floptcg.state.PlayerState

sealed interface ResolvedReference {
  data class Player(val id: PlayerId) : ResolvedReference
  data class Area(val player: PlayerId, val area: GameArea) : ResolvedReference
  data class Card(val id: com.lucasalfare.floptcg.core.CardInstanceId) : ResolvedReference
  data class Cards(val ids: List<com.lucasalfare.floptcg.core.CardInstanceId>) : ResolvedReference
  data class Don(val id: com.lucasalfare.floptcg.core.DonInstanceId) : ResolvedReference
  data class Dons(val ids: List<com.lucasalfare.floptcg.core.DonInstanceId>) : ResolvedReference
  data class Battle(val value: com.lucasalfare.floptcg.state.BattleState) : ResolvedReference
}

class ReferenceResolver {
  fun resolve(
    reference: Reference,
    context: EffectContext,
  ): EvaluationResult<ResolvedReference> {
    return when (reference.kind) {
      ReferenceForm.SOURCE -> {
        if (context.gameState.cards.containsKey(context.source)) {
          success(ResolvedReference.Card(context.source))
        } else {
          failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "SOURCE instance ${context.source} is no longer available")
        }
      }

      ReferenceForm.EVENT_OBJECT -> {
        val id = context.eventObject
        if (!context.allowEventObject || id == null) {
          failure(
            EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT, "EVENT_OBJECT is unavailable outside its authorized event"
          )
        } else {
          success(ResolvedReference.Card(id))
        }
      }

      ReferenceForm.PLAYER -> {
        val role = reference.role ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "PLAYER reference has no role")
        resolvePlayerRole(role, context).map { ResolvedReference.Player(it) }
      }

      ReferenceForm.AREA -> resolveArea(reference, context)

      ReferenceForm.SELECTED_OBJECT -> {
        val selectionId = reference.selection ?: return failure(
          EvaluationErrorCode.INVALID_CONTEXT, "SELECTED_OBJECT has no selection id"
        )
        val selection = context.selections[selectionId] ?: return failure(
          EvaluationErrorCode.SELECTION_NOT_FOUND, "Selection '$selectionId' does not exist"
        )
        val total = selection.cards.size + selection.dons.size
        if (total != 1) {
          failure(
            EvaluationErrorCode.SELECTION_CARDINALITY_INVALID, "SELECTED_OBJECT '$selectionId' contains $total objects"
          )
        } else if (selection.cards.size == 1) {
          success(ResolvedReference.Card(selection.cards.single()))
        } else {
          success(ResolvedReference.Don(selection.dons.single()))
        }
      }

      ReferenceForm.SELECTED_SET -> {
        val selectionId =
          reference.selection ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "SELECTED_SET has no selection id")
        val selection = context.selections[selectionId] ?: return failure(
          EvaluationErrorCode.SELECTION_NOT_FOUND, "Selection '$selectionId' does not exist"
        )
        when {
          selection.cards.isNotEmpty() && selection.dons.isNotEmpty() -> failure(
            EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Selection '$selectionId' mixes CARD and DON objects"
          )

          selection.objectKind == CardObjectKind.CARD -> success(ResolvedReference.Cards(selection.cards))
          selection.objectKind == CardObjectKind.DON -> success(ResolvedReference.Dons(selection.dons))
          selection.cards.isNotEmpty() -> success(ResolvedReference.Cards(selection.cards))
          selection.dons.isNotEmpty() -> success(ResolvedReference.Dons(selection.dons))
          else -> failure(
            EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Empty selection '$selectionId' has no CARD/DON object kind"
          )
        }
      }

      ReferenceForm.TEXT_DESIGNATED_OBJECT -> {
        val designation = reference.designation ?: return failure(
          EvaluationErrorCode.INVALID_CONTEXT, "TEXT_DESIGNATED_OBJECT has no designation"
        )
        val id = context.textDesignatedObjects[designation] ?: return failure(
          EvaluationErrorCode.REFERENCE_NOT_FOUND, "No exact object was registered for designation '$designation'"
        )
        success(ResolvedReference.Card(id))
      }

      ReferenceForm.ATTACKER -> {
        val battle = context.battle
        if (!context.allowAttacker || battle == null) {
          failure(
            EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT, "ATTACKER is available only in the authorized battle context"
          )
        } else {
          success(ResolvedReference.Card(battle.attacker))
        }
      }

      ReferenceForm.ATTACK_TARGET -> {
        val battle = context.battle ?: return failure(
          EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT, "ATTACK_TARGET requires an active battle"
        )
        success(ResolvedReference.Card(battle.currentTarget))
      }

      ReferenceForm.BATTLE -> {
        val battle = context.battle ?: return failure(
          EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT, "BATTLE requires an active battle"
        )
        success(ResolvedReference.Battle(battle))
      }

      ReferenceForm.TOP_CARD -> resolveTopCard(reference, context)

      ReferenceForm.CANDIDATE -> when (val candidate = context.candidate) {
        is ContextObject.Card -> success(ResolvedReference.Card(candidate.id))
        is ContextObject.Don -> success(ResolvedReference.Don(candidate.id))
        null -> failure(
          EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT, "CANDIDATE is available only while evaluating a filter"
        )
      }
    }
  }

  fun resolvePlayerRole(
    role: PlayerRole,
    context: EffectContext,
  ): EvaluationResult<PlayerId> {
    context.playerRoles[role]?.let { return success(it) }

    val turnPlayer = context.gameState.turnState?.turnPlayer
    return when (role) {
      PlayerRole.TURN_PLAYER -> turnPlayer?.let(::success) ?: failure(
        EvaluationErrorCode.MISSING_CONTEXT, "TURN_PLAYER is unavailable before turn state exists"
      )

      PlayerRole.NON_TURN_PLAYER -> {
        val current = turnPlayer ?: return failure(
          EvaluationErrorCode.MISSING_CONTEXT, "NON_TURN_PLAYER is unavailable before turn state exists"
        )
        val others = context.gameState.players.keys.filter { it != current }
        if (context.gameState.players.size != 2 || others.size != 1) {
          failure(EvaluationErrorCode.INVALID_CONTEXT, "NON_TURN_PLAYER requires exactly two registered players")
        } else {
          success(others.single())
        }
      }

      PlayerRole.OWNER, PlayerRole.CONTROLLER -> resolveRoleFromSubject(role, context)

      else -> failure(
        EvaluationErrorCode.MISSING_CONTEXT, "Player role $role was not supplied by the execution context"
      )
    }
  }

  private fun resolveRoleFromSubject(
    role: PlayerRole,
    context: EffectContext,
  ): EvaluationResult<PlayerId> {
    return when (val subject = context.roleSubject) {
      is ContextObject.Card -> {
        val card = context.gameState.cards[subject.id] ?: return failure(
          EvaluationErrorCode.REFERENCE_NOT_FOUND, "Role subject card ${subject.id} is unavailable"
        )
        success(if (role == PlayerRole.OWNER) card.owner else card.controller)
      }

      is ContextObject.Don -> {
        val don = context.gameState.dons[subject.id] ?: return failure(
          EvaluationErrorCode.REFERENCE_NOT_FOUND, "Role subject DON ${subject.id} is unavailable"
        )
        if (role == PlayerRole.OWNER) success(don.owner)
        else findDonController(subject.id, context)
      }

      null -> failure(EvaluationErrorCode.MISSING_CONTEXT, "$role requires a contextual object")
    }
  }

  private fun findDonController(
    donId: com.lucasalfare.floptcg.core.DonInstanceId,
    context: EffectContext,
  ): EvaluationResult<PlayerId> {
    for ((playerId, player) in context.gameState.players) {
      if (donId in player.donDeck.dons || donId in player.costArea.dons) return success(playerId)
    }
    val host = context.gameState.cards.values.firstOrNull { donId in it.attachedDon } ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND, "DON $donId has no current controller"
    )
    return success(host.controller)
  }

  private fun resolveArea(
    reference: Reference,
    context: EffectContext,
  ): EvaluationResult<ResolvedReference> {
    val playerReference =
      reference.player ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "AREA reference has no player")
    val playerResult = resolve(playerReference, context)
    if (playerResult is EvaluationResult.Failure) return playerResult
    val player = (playerResult as EvaluationResult.Success).value as? ResolvedReference.Player ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "AREA.player must resolve to a player"
    )
    val areaName =
      reference.areaName ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "AREA reference has no area name")
    val gameArea = areaName.toGameArea()
    if (context.gameState.players[player.id] == null) {
      return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Player ${player.id} is not in GameState")
    }
    return success(ResolvedReference.Area(player.id, gameArea))
  }

  private fun resolveTopCard(
    reference: Reference,
    context: EffectContext,
  ): EvaluationResult<ResolvedReference> {
    val playerReference =
      reference.player ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "TOP_CARD has no player")
    val areaReference = reference.area ?: return failure(EvaluationErrorCode.INVALID_CONTEXT, "TOP_CARD has no area")

    val playerResult = resolve(playerReference, context)
    val areaResult = resolve(areaReference, context)
    if (playerResult is EvaluationResult.Failure) return playerResult
    if (areaResult is EvaluationResult.Failure) return areaResult
    val player = (playerResult as EvaluationResult.Success).value as? ResolvedReference.Player ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "TOP_CARD.player must resolve to a player"
    )
    val area = (areaResult as EvaluationResult.Success).value as? ResolvedReference.Area ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "TOP_CARD.area must resolve to an area"
    )
    if (player.id != area.player) {
      return failure(EvaluationErrorCode.INVALID_CONTEXT, "TOP_CARD.player does not match TOP_CARD.area.player")
    }
    val areaState = context.gameState.players[player.id]?.areaState(area.area)
      ?: return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Area ${area.area} does not exist")

    return when {
      areaState.cards.isNotEmpty() -> success(ResolvedReference.Card(areaState.cards.first()))
      areaState.dons.isNotEmpty() -> success(ResolvedReference.Don(areaState.dons.first()))
      else -> failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Area ${area.area} is empty")
    }
  }
}

internal fun FclArea.toGameArea(): GameArea = GameArea.valueOf(name)

internal fun PlayerState.areaState(area: GameArea): AreaState = when (area) {
  GameArea.DECK -> deck
  GameArea.DON_DECK -> donDeck
  GameArea.HAND -> hand
  GameArea.TRASH -> trash
  GameArea.LEADER_AREA -> leaderArea
  GameArea.CHARACTER_AREA -> characterArea
  GameArea.STAGE_AREA -> stageArea
  GameArea.COST_AREA -> costArea
  GameArea.LIFE_AREA -> lifeArea
}
