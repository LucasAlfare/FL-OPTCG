package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.card.EffectiveCardProperties
import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.fcl.model.*

class ValueEvaluator(
  private val referenceResolver: ReferenceResolver = ReferenceResolver(),
) {
  fun evaluate(
    value: Value,
    context: EffectContext,
    expectedType: ExpectedValueType = ExpectedValueType.ANY,
  ): EvaluationResult<Any> {
    val forms = listOfNotNull(
      value.literal,
      value.property,
      value.countArea,
      value.countObjects,
      value.countSelection,
      value.donCount,
      value.donGiven,
      value.sumCost,
      value.countGroups,
      value.scale,
    )
    if (forms.size != 1) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Value must contain exactly one form")
    }

    val result: EvaluationResult<Any> = when {
      value.literal != null -> evaluateLiteral(value.literal)
      value.property != null -> evaluatePropertyValue(value.property, context)
      value.countArea != null -> evaluateCountArea(value.countArea, context)
      value.countObjects != null -> evaluateCountObjects(value.countObjects, context)
      value.countSelection != null -> evaluateCountSelection(value.countSelection, context)
      value.donCount != null -> evaluateDonCount(value.donCount, context)
      value.donGiven != null -> evaluateDonGiven(value.donGiven, context)
      value.sumCost != null -> evaluateSumCost(value.sumCost, context)
      value.countGroups != null -> evaluateCountGroups(value.countGroups, context)
      value.scale != null -> evaluateScale(value.scale, context)
      else -> failure(EvaluationErrorCode.INVALID_EXPRESSION, "Value has no recognized form")
    }

    return result.flatMap { evaluated ->
      if (expectedType.accepts(evaluated)) success(evaluated)
      else failure(
        EvaluationErrorCode.VALUE_TYPE_MISMATCH,
        "Expected $expectedType but received ${evaluated::class.simpleName}",
      )
    }
  }

  internal fun readProperty(
    reference: ResolvedReference,
    property: PropertyName,
    context: EffectContext,
  ): EvaluationResult<Any> {
    return when (reference) {
      is ResolvedReference.Card -> {
        val properties = cardProperties(reference.id, context)
        if (properties !is EvaluationResult.Success) return properties.asFailure()
        propertyValue(properties.value, property)
      }

      is ResolvedReference.Don -> readDonProperty(reference.id, property, context)

      else -> failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
        "Property $property requires a card or DON instance",
      )
    }
  }

  private fun evaluateLiteral(value: LiteralValue): EvaluationResult<Any> = when (value) {
    is LiteralValue.Str -> success(value.value)
    is LiteralValue.IntVal -> success(value.value)
    is LiteralValue.BoolVal -> success(value.value)
  }

  private fun evaluatePropertyValue(
    property: PropertyName,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val subject = context.valueSubject ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "Value.property has no subject in the current FCL model; provide an explicit valueSubject or correct the model",
    )
    val resolved = referenceResolver.resolve(subject, context)
    if (resolved !is EvaluationResult.Success) return resolved.asFailure()
    return readProperty(resolved.value, property, context)
  }

  private fun evaluateCountArea(
    count: CountArea,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val playerResult = referenceResolver.resolve(count.player, context)
    if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
    val player = (playerResult.value as? ResolvedReference.Player)?.id
      ?: return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "count_area.player must resolve to a player")
    val areaState = context.gameState.players[player]?.areaState(count.area.toGameArea()) ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "Area ${count.area} does not exist for player $player"
    )
    return success((areaState.cards.size + areaState.dons.size).toLong())
  }

  private fun evaluateCountObjects(
    count: CountObjects,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val playerReference = count.player ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "count_objects.player is required by the current model"
    )
    val playerResult = referenceResolver.resolve(playerReference, context)
    if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
    val player = (playerResult.value as? ResolvedReference.Player)?.id
      ?: return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "count_objects.player must resolve to a player")
    val objectKind = count.objectKind ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "count_objects.object is required by the current model"
    )
    val areaState = context.gameState.players[player]?.areaState(count.area.toGameArea()) ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "Area ${count.area} does not exist for player $player"
    )
    val filter = count.filter ?: return success(
      when (objectKind) {
        CardObjectKind.CARD -> areaState.cards.size.toLong()
        CardObjectKind.DON -> areaState.dons.size.toLong()
      }
    )

    var matches = 0L
    val evaluator = ConditionEvaluator(referenceResolver, this)
    when (objectKind) {
      CardObjectKind.CARD -> {
        for (id in areaState.cards) {
          val readable = ensureReadable(id, context)
          if (readable is EvaluationResult.Failure) return readable
          val filtered = evaluator.evaluate(filter, context.copy(candidate = ContextObject.Card(id)))
          if (filtered !is EvaluationResult.Success) return filtered.asFailure()
          if (filtered.value) matches++
        }
      }

      CardObjectKind.DON -> {
        for (id in areaState.dons) {
          val filtered = evaluator.evaluate(filter, context.copy(candidate = ContextObject.Don(id)))
          if (filtered !is EvaluationResult.Success) return filtered.asFailure()
          if (filtered.value) matches++
        }
      }
    }
    return success(matches)
  }

  private fun evaluateCountSelection(
    count: CountSelection,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val selection = context.selections[count.selection] ?: return failure(
      EvaluationErrorCode.SELECTION_NOT_FOUND,
      "Selection '${count.selection}' does not exist"
    )
    if (selection.cards.isNotEmpty() && selection.dons.isNotEmpty()) {
      return failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
        "Selection '${count.selection}' mixes CARD and DON objects"
      )
    }
    return success((selection.cards.size + selection.dons.size).toLong())
  }

  private fun evaluateDonCount(
    count: DonCount,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val player = context.donCountPlayer ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "DON count requires an explicit player binding"
    )
    val state = context.gameState.players[player] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "Player $player does not exist"
    )
    val result = when (count.scope) {
      DonCountScope.COST_AREA -> state.costArea.dons.size
      DonCountScope.DON_DECK -> state.donDeck.dons.size
      DonCountScope.FIELD -> state.leaderArea.dons.size + state.characterArea.dons.size + state.stageArea.dons.size + state.costArea.dons.size
    }
    return success(result.toLong())
  }

  private fun evaluateDonGiven(
    count: DonGiven,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val resolved = referenceResolver.resolve(count.subject, context)
    if (resolved !is EvaluationResult.Success) return resolved.asFailure()
    val card = (resolved.value as? ResolvedReference.Card)?.id ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH,
      "don_given.subject must resolve to a card"
    )
    val instance = context.gameState.cards[card] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "Card instance $card is unavailable"
    )
    return success(instance.attachedDon.size.toLong())
  }

  private fun evaluateSumCost(
    sum: SumCost,
    context: EffectContext,
  ): EvaluationResult<Any> = failure(
    EvaluationErrorCode.INVALID_CONTEXT,
    "The current SumCost model does not retain the required selection id; refusing to reinterpret it as an area sum",
  )

  private fun evaluateCountGroups(
    groups: CountGroups,
    context: EffectContext,
  ): EvaluationResult<Any> {
    if (groups.groupSize <= 0) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "count_groups.group_size must be positive")
    }
    return evaluateCountSource(groups.countSource, context).map { it / groups.groupSize.toLong() }
  }

  private fun evaluateScale(
    scale: Scale,
    context: EffectContext,
  ): EvaluationResult<Any> {
    if (scale.multiplier <= 0) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "scale.multiplier must be positive")
    }
    return evaluateCountSource(scale.countSource, context).flatMap { count ->
      if (count < 0L) {
        failure(EvaluationErrorCode.INVALID_EXPRESSION, "scale count cannot be negative")
      } else if (count != 0L && scale.multiplier.toLong() > Long.MAX_VALUE / count) {
        failure(EvaluationErrorCode.ARITHMETIC_OVERFLOW, "scale multiplication overflow")
      } else {
        success(count * scale.multiplier.toLong())
      }
    }
  }

  private fun evaluateCountSource(
    source: CountSource,
    context: EffectContext,
  ): EvaluationResult<Long> {
    val forms =
      listOfNotNull(source.countArea, source.countObjects, source.countSelection, source.donCount, source.donGiven)
    if (forms.size != 1) return failure(
      EvaluationErrorCode.INVALID_EXPRESSION,
      "CountSource must contain exactly one form"
    )
    val value = Value(
      countArea = source.countArea,
      countObjects = source.countObjects,
      countSelection = source.countSelection,
      donCount = source.donCount,
      donGiven = source.donGiven,
    )
    return evaluate(value, context, ExpectedValueType.NUMBER).flatMap { result ->
      (result as? Long)?.let(::success) ?: failure(
        EvaluationErrorCode.VALUE_TYPE_MISMATCH,
        "CountSource did not produce an integer"
      )
    }
  }

  private fun cardProperties(
    id: CardInstanceId,
    context: EffectContext,
  ): EvaluationResult<EffectiveCardProperties> {
    val characteristicContext = context.characteristicContext ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT,
      "Card properties require a turn-player context"
    )
    val properties =
      context.propertiesProvider.snapshot(id, context.gameState, characteristicContext) ?: return failure(
        EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
        "Properties for card instance $id are unavailable"
      )
    return success(properties)
  }

  private fun propertyValue(
    properties: EffectiveCardProperties,
    property: PropertyName,
  ): EvaluationResult<Any> = when (property) {
    PropertyName.CATEGORY -> success(properties.category)
    PropertyName.NAME -> success(properties.effectiveNames)
    PropertyName.COLOR -> success(properties.colors)
    PropertyName.TYPE -> success(properties.types)
    PropertyName.ATTRIBUTE -> success(properties.attributes)
    PropertyName.POWER -> properties.effectivePower?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Effective Power is unavailable")

    PropertyName.BASE_POWER -> properties.basePower?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Base Power is unavailable")

    PropertyName.COST -> properties.effectiveCost?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Effective Cost is unavailable")

    PropertyName.BASE_COST -> properties.baseCost?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Base Cost is unavailable")

    PropertyName.LEADER_LIFE -> properties.life?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Leader Life is unavailable")

    PropertyName.COUNTER -> properties.counter?.let { success(it.toLong()) }
      ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "Counter is unavailable")

    PropertyName.STATE -> properties.state?.let { success(it) } ?: failure(
      EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
      "Card State is unavailable"
    )

    PropertyName.AREA -> properties.area?.let { success(it) } ?: failure(
      EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
      "Card Area is unavailable"
    )

    PropertyName.PLAYER_CONTEXT -> success(properties.controller)
    PropertyName.OWNER -> success(properties.owner)
    PropertyName.CONTROLLER -> success(properties.controller)
    PropertyName.KEYWORD_EFFECT -> success(properties.printedKeywordEffects)
    PropertyName.KEYWORD -> failure(
      EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
      "The current EffectiveCardProperties model does not expose KEYWORD separately from KEYWORD_EFFECT",
    )

    PropertyName.DON_GIVEN_TO_CARD -> success(properties.donGiven.toLong())
  }

  private fun readDonProperty(
    id: com.lucasalfare.floptcg.core.DonInstanceId,
    property: PropertyName,
    context: EffectContext,
  ): EvaluationResult<Any> {
    val don = context.gameState.dons[id] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND,
      "DON instance $id is unavailable"
    )
    return when (property) {
      PropertyName.STATE -> don.state?.let { success(it) } ?: failure(
        EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
        "Attached DON has no state"
      )

      PropertyName.OWNER -> success(don.owner)
      PropertyName.CONTROLLER, PropertyName.PLAYER_CONTEXT -> {
        val controller = context.gameState.players.entries.firstOrNull { (_, player) ->
          id in player.donDeck.dons || id in player.costArea.dons || id in player.leaderArea.dons || id in player.characterArea.dons || id in player.stageArea.dons
        }?.key ?: context.gameState.cards.values.firstOrNull { id in it.attachedDon }?.controller
        controller?.let(::success) ?: failure(
          EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
          "DON controller is unavailable"
        )
      }

      PropertyName.AREA -> {
        val area = context.gameState.players.entries.firstNotNullOfOrNull { (playerId, player) ->
          GameArea.entries.firstOrNull { area -> id in player.areaState(area).dons }?.let { playerId to it }
        }?.second
        area?.let(::success) ?: failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "DON area is unavailable")
      }

      PropertyName.DON_GIVEN_TO_CARD -> failure(
        EvaluationErrorCode.PROPERTY_NOT_AVAILABLE,
        "DON_GIVEN_TO_CARD is not a DON property"
      )

      else -> failure(EvaluationErrorCode.PROPERTY_NOT_AVAILABLE, "$property is not defined for DON instances")
    }
  }

  internal fun ensureReadable(id: CardInstanceId, context: EffectContext): EvaluationResult<Unit> {
    val location = context.gameState.players.entries.firstNotNullOfOrNull { (playerId, player) ->
      GameArea.entries.firstOrNull { area -> id in player.areaState(area).cards }?.let { playerId to it }
    } ?: return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Card $id has no current area")
    val hidden = location.second in setOf(GameArea.DECK, GameArea.HAND, GameArea.LIFE_AREA)
    return if (!hidden || id in context.readableHiddenCards) success(Unit)
    else failure(
      EvaluationErrorCode.INFORMATION_NOT_AVAILABLE,
      "Card $id is hidden and is not readable in this context"
    )
  }
}

enum class ExpectedValueType {
  ANY, NUMBER, STRING, BOOLEAN,
}

private fun ExpectedValueType.accepts(value: Any): Boolean = when (this) {
  ExpectedValueType.ANY -> true
  ExpectedValueType.NUMBER -> value is Number
  ExpectedValueType.STRING -> value is String
  ExpectedValueType.BOOLEAN -> value is Boolean
}
