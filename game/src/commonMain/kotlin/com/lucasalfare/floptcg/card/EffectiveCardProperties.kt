package com.lucasalfare.floptcg.card

import com.lucasalfare.floptcg.core.CardAttribute
import com.lucasalfare.floptcg.core.CardCategory
import com.lucasalfare.floptcg.core.CardColor
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.CardState
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.fcl.model.KeywordEffectKind

data class EffectiveCardProperties(
  val instanceId: CardInstanceId,
  val number: String,
  val printingId: String?,
  val category: CardCategory,
  val effectiveNames: Set<String>,
  val colors: Set<CardColor>,
  val types: Set<String>,
  val attributes: Set<CardAttribute>,
  val basePower: Int?,
  val effectivePower: Int?,
  val baseCost: Int?,
  val effectiveCost: Int?,
  val life: Int?,
  val counter: Int?,
  val state: CardState?,
  val area: GameArea?,
  val owner: PlayerId,
  val controller: PlayerId,
  val donGiven: Int,
  val printedKeywordEffects: Set<KeywordEffectKind>,
)