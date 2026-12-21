package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.CardFace
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId

data class CardInstance(
  val id: CardInstanceId,
  val number: String,
  val printingId: String? = null,
  val owner: PlayerId,
  val controller: PlayerId,
  val state: CardState? = null,
  val face: CardFace = CardFace.FACE_UP,
  val attachedDon: List<DonInstanceId> = emptyList(),
  val playedThisTurn: Boolean = false,
)