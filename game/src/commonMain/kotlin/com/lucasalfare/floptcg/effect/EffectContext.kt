package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.card.CardCatalog
import com.lucasalfare.floptcg.card.CardPropertiesProvider
import com.lucasalfare.floptcg.card.CharacteristicContext
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.event.CharacterKo
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.fcl.model.PlayerRole
import com.lucasalfare.floptcg.state.BattleState
import com.lucasalfare.floptcg.state.GameState

sealed interface ContextObject {
  data class Card(val id: CardInstanceId) : ContextObject
  data class Don(val id: DonInstanceId) : ContextObject
}

data class SelectionResult(
  val cards: List<CardInstanceId> = emptyList(),
  val dons: List<DonInstanceId> = emptyList(),
)

data class LookResult(
  val cards: List<CardInstanceId>,
)

data class RevealResult(
  val cards: List<CardInstanceId>,
  val recipients: Set<PlayerId>,
  val isPublic: Boolean,
)

data class EffectContext(
  val gameState: GameState,
  val cardCatalog: CardCatalog,
  val source: CardInstanceId,
  val playerRoles: Map<PlayerRole, PlayerId>,
  val event: GameEvent? = null,
  val eventObject: CardInstanceId? = (event as? CharacterKo)?.victim,
  val battle: BattleState? = gameState.battleState,
  val selections: Map<String, SelectionResult> = emptyMap(),
  val looks: Map<String, LookResult> = emptyMap(),
  val reveals: Map<String, RevealResult> = emptyMap(),
  val textDesignatedObjects: Map<String, CardInstanceId> = emptyMap(),
  val candidate: ContextObject? = null,
  val roleSubject: ContextObject? = ContextObject.Card(source),
  val valueSubject: com.lucasalfare.floptcg.fcl.model.Reference? = null,
  val donCountPlayer: PlayerId? = playerRoles[PlayerRole.YOU],
  val allowEventObject: Boolean = false,
  val allowAttacker: Boolean = false,
  val allowEventActivatedBy: Boolean = false,
  val readableHiddenCards: Set<CardInstanceId> = emptySet(),
  val propertiesProvider: CardPropertiesProvider = CardPropertiesProvider(cardCatalog),
  val characteristicContext: CharacteristicContext? = gameState.turnState?.let {
    CharacteristicContext(it.turnPlayer)
  },
)
