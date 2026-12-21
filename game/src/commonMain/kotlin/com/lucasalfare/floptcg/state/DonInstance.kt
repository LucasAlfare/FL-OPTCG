package com.lucasalfare.floptcg.state

import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId

data class DonInstance(
  val id: DonInstanceId,
  val owner: PlayerId,
  val state: CardState? = null,
)