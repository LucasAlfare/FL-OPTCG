package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.GameArea
import com.lucasalfare.floptcg.event.EventResolved
import com.lucasalfare.floptcg.fcl.model.*

class ConditionEvaluator(
  private val referenceResolver: ReferenceResolver = ReferenceResolver(),
  private val valueEvaluator: ValueEvaluator = ValueEvaluator(referenceResolver),
) {
  fun evaluate(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val forms = listOfNotNull(condition.all, condition.any, condition.not, condition.test)
    if (forms.size != 1) {
      return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Condition must contain exactly one form")
    }

    condition.all?.let { children ->
      if (children.isEmpty()) return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Condition.all cannot be empty")
      for (child in children) {
        val result = evaluate(child, context)
        if (result !is EvaluationResult.Success) return result.asFailure()
        if (!result.value) return success(false)
      }
      return success(true)
    }

    condition.any?.let { children ->
      if (children.isEmpty()) return failure(EvaluationErrorCode.INVALID_EXPRESSION, "Condition.any cannot be empty")
      for (child in children) {
        val result = evaluate(child, context)
        if (result !is EvaluationResult.Success) return result.asFailure()
        if (result.value) return success(true)
      }
      return success(false)
    }

    condition.not?.let { child ->
      return evaluate(child, context).map { !it }
    }

    return when (condition.test) {
      TestKind.PROPERTY_COMPARE -> evaluatePropertyCompare(condition, context)
      TestKind.PLAYER_TURN -> evaluatePlayerTurn(condition, context)
      TestKind.DON_GIVEN_TO_SOURCE -> evaluateDonGivenToSource(condition, context)
      TestKind.DON_IN_FIELD -> evaluateDonInField(condition, context)
      TestKind.AREA_COUNT -> evaluateAreaCount(condition, context)
      TestKind.OBJECT_COUNT -> evaluateObjectCount(condition, context)
      TestKind.SUM_COST -> evaluateSumCost(condition, context)
      TestKind.EVENT_ACTIVATED_BY -> evaluateEventActivatedBy(condition, context)
      TestKind.COLOR_SET_COMPARE -> evaluateColorSetCompare(condition, context)
      TestKind.INSTANCE_IDENTITY_COMPARE -> evaluateInstanceIdentityCompare(condition, context)
      null -> failure(EvaluationErrorCode.INVALID_EXPRESSION, "Condition has no test")
    }
  }

  private fun evaluatePropertyCompare(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val subject =
      condition.subject ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "PROPERTY_COMPARE requires subject")
    val property =
      condition.property ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "PROPERTY_COMPARE requires property")
    val operator =
      condition.operator ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "PROPERTY_COMPARE requires operator")
    val resolved = referenceResolver.resolve(subject, context)
    if (resolved !is EvaluationResult.Success) return resolved.asFailure()
    val actual = valueEvaluator.readProperty(resolved.value, property, context)
    if (actual !is EvaluationResult.Success) return actual.asFailure()

    if (operator == CompareOperator.INCLUSIVE_RANGE) {
      val minimum =
        condition.minimum ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "INCLUSIVE_RANGE requires minimum")
      val maximum =
        condition.maximum ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "INCLUSIVE_RANGE requires maximum")
      if (minimum > maximum) {
        return failure(EvaluationErrorCode.INVALID_EXPRESSION, "INCLUSIVE_RANGE minimum exceeds maximum")
      }
      val actualNumber =
        actual.value as? Number ?: return failure(EvaluationErrorCode.VALUE_TYPE_MISMATCH, "$property is not numeric")
      val value = actualNumber.toLong()
      return success(value in minimum..maximum)
    }

    val expectedValue =
      condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "PROPERTY_COMPARE requires value")
    val expected = valueEvaluator.evaluate(expectedValue, context)
    if (expected !is EvaluationResult.Success) return expected.asFailure()
    return compare(actual.value, expected.value, operator, property)
  }

  private fun evaluatePlayerTurn(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val value = condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "PLAYER_TURN requires value")
    val evaluated = valueEvaluator.evaluate(value, context, ExpectedValueType.STRING)
    if (evaluated !is EvaluationResult.Success) return evaluated.asFailure()
    val you = context.playerRoles[PlayerRole.YOU] ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT, "PLAYER_TURN requires the YOU role"
    )
    val turnPlayer = context.gameState.turnState?.turnPlayer ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT, "PLAYER_TURN requires turn state"
    )
    return when (evaluated.value) {
      "YOUR_TURN" -> success(turnPlayer == you)
      "OPPONENT_TURN" -> success(turnPlayer != you)
      else -> failure(EvaluationErrorCode.INVALID_EXPRESSION, "PLAYER_TURN value must be YOUR_TURN or OPPONENT_TURN")
    }
  }

  private fun evaluateDonGivenToSource(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val operator = condition.operator ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "DON_GIVEN_TO_SOURCE requires operator"
    )
    val value =
      condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "DON_GIVEN_TO_SOURCE requires value")
    val source = context.gameState.cards[context.source] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND, "SOURCE instance is unavailable"
    )
    val expected = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (expected !is EvaluationResult.Success) return expected.asFailure()
    return compare(source.attachedDon.size.toLong(), expected.value, operator, null)
  }

  private fun evaluateDonInField(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val playerReference =
      condition.player ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "DON_IN_FIELD requires player")
    val operator =
      condition.operator ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "DON_IN_FIELD requires operator")
    val value = condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "DON_IN_FIELD requires value")
    val playerResult = referenceResolver.resolve(playerReference, context)
    if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
    val playerId = (playerResult.value as? ResolvedReference.Player)?.id
      ?: return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "DON_IN_FIELD.player must resolve to a player")
    val player = context.gameState.players[playerId] ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND, "Player $playerId does not exist"
    )
    val count = listOf(
      GameArea.LEADER_AREA,
      GameArea.CHARACTER_AREA,
      GameArea.STAGE_AREA,
      GameArea.COST_AREA,
    ).sumOf { player.areaState(it).dons.size }.toLong()
    val expected = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (expected !is EvaluationResult.Success) return expected.asFailure()
    return compare(count, expected.value, operator, null)
  }

  private fun evaluateAreaCount(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val playerReference =
      condition.player ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "AREA_COUNT requires player")
    val area = condition.area ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "AREA_COUNT requires area")
    val operator =
      condition.operator ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "AREA_COUNT requires operator")
    val value = condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "AREA_COUNT requires value")
    val playerResult = referenceResolver.resolve(playerReference, context)
    if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
    val playerId = (playerResult.value as? ResolvedReference.Player)?.id
      ?: return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "AREA_COUNT.player must resolve to a player")
    val areaState = context.gameState.players[playerId]?.areaState(area.toGameArea()) ?: return failure(
      EvaluationErrorCode.REFERENCE_NOT_FOUND, "Area $area does not exist for player $playerId"
    )
    val count = (areaState.cards.size + areaState.dons.size).toLong()
    val expected = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (expected !is EvaluationResult.Success) return expected.asFailure()
    return compare(count, expected.value, operator, null)
  }

  private fun evaluateObjectCount(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val objectKind =
      condition.objectKind ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "OBJECT_COUNT requires object")
    val areas = condition.areas ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "OBJECT_COUNT requires areas")
    if (areas.isEmpty()) return failure(EvaluationErrorCode.INVALID_EXPRESSION, "OBJECT_COUNT areas cannot be empty")
    val operator =
      condition.operator ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "OBJECT_COUNT requires operator")
    val value = condition.value ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "OBJECT_COUNT requires value")
    val filterEvaluator = ConditionEvaluator(referenceResolver, valueEvaluator)
    var count = 0L

    for (areaReference in areas) {
      val resolvedArea = referenceResolver.resolve(areaReference, context)
      if (resolvedArea !is EvaluationResult.Success) return resolvedArea.asFailure()
      val area = resolvedArea.value as? ResolvedReference.Area ?: return failure(
        EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "OBJECT_COUNT areas must resolve to AREA references"
      )
      if (condition.player != null) {
        val playerResult = referenceResolver.resolve(condition.player, context)
        if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
        val playerId = (playerResult.value as? ResolvedReference.Player)?.id
          ?: return failure(EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "OBJECT_COUNT.player must resolve to a player")
        if (area.player != playerId) continue
      }
      val areaState = context.gameState.players[area.player]?.areaState(area.area)
        ?: return failure(EvaluationErrorCode.REFERENCE_NOT_FOUND, "Area ${area.area} does not exist")
      when (objectKind) {
        CardObjectKind.CARD -> for (id in areaState.cards) {
          val candidate = context.copy(candidate = ContextObject.Card(id))
          if (condition.filter == null) count++
          else {
            val result = filterEvaluator.evaluate(condition.filter, candidate)
            if (result !is EvaluationResult.Success) return result.asFailure()
            if (result.value) count++
          }
        }

        CardObjectKind.DON -> for (id in areaState.dons) {
          val candidate = context.copy(candidate = ContextObject.Don(id))
          if (condition.filter == null) count++
          else {
            val result = filterEvaluator.evaluate(condition.filter, candidate)
            if (result !is EvaluationResult.Success) return result.asFailure()
            if (result.value) count++
          }
        }
      }
    }

    val expected = valueEvaluator.evaluate(value, context, ExpectedValueType.NUMBER)
    if (expected !is EvaluationResult.Success) return expected.asFailure()
    return compare(count, expected.value, operator, null)
  }

  private fun evaluateSumCost(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> = failure(
    EvaluationErrorCode.INVALID_CONTEXT,
    "The current Condition model does not retain SUM_COST.selection; refusing to reinterpret it as an area sum",
  )

  private fun evaluateEventActivatedBy(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    if (!context.allowEventActivatedBy) {
      return failure(
        EvaluationErrorCode.REFERENCE_OUT_OF_CONTEXT,
        "EVENT_ACTIVATED_BY is outside its authorized activation condition"
      )
    }
    val event = context.event as? EventResolved ?: return failure(
      EvaluationErrorCode.MISSING_CONTEXT, "EVENT_ACTIVATED_BY requires an EventResolved context"
    )
    val playerReference =
      condition.player ?: return failure(EvaluationErrorCode.INVALID_EXPRESSION, "EVENT_ACTIVATED_BY requires player")
    val playerResult = referenceResolver.resolve(playerReference, context)
    if (playerResult !is EvaluationResult.Success) return playerResult.asFailure()
    val playerId = (playerResult.value as? ResolvedReference.Player)?.id ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "EVENT_ACTIVATED_BY.player must resolve to a player"
    )
    return success(event.player == playerId)
  }

  private fun evaluateColorSetCompare(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val first = condition.subjectA ?: condition.subject ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "COLOR_SET_COMPARE requires subject_a/subject"
    )
    val second = condition.subjectB ?: condition.otherSubject ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "COLOR_SET_COMPARE requires subject_b/other_subject"
    )
    val relation = condition.relation ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "COLOR_SET_COMPARE requires relation"
    )
    val left = resolveColors(first, context)
    if (left !is EvaluationResult.Success) return left.asFailure()
    val right = resolveColors(second, context)
    if (right !is EvaluationResult.Success) return right.asFailure()
    return when (relation) {
      "DISJOINT" -> success(left.value.intersect(right.value).isEmpty())
      "OVERLAPS" -> success(left.value.intersect(right.value).isNotEmpty())
      "EQUAL" -> success(left.value == right.value)
      else -> failure(EvaluationErrorCode.INVALID_EXPRESSION, "Unknown COLOR_SET_COMPARE relation '$relation'")
    }
  }

  private fun evaluateInstanceIdentityCompare(
    condition: Condition,
    context: EffectContext,
  ): EvaluationResult<Boolean> {
    val first = condition.subjectA ?: condition.subject ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "INSTANCE_IDENTITY_COMPARE requires subject_a/subject"
    )
    val second = condition.subjectB ?: condition.otherSubject ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "INSTANCE_IDENTITY_COMPARE requires subject_b/other_subject"
    )
    val relation = condition.relation ?: return failure(
      EvaluationErrorCode.INVALID_EXPRESSION, "INSTANCE_IDENTITY_COMPARE requires relation"
    )
    val left = referenceResolver.resolve(first, context)
    if (left !is EvaluationResult.Success) return left.asFailure()
    val right = referenceResolver.resolve(second, context)
    if (right !is EvaluationResult.Success) return right.asFailure()
    val leftId = (left.value as? ResolvedReference.Card)?.id ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "First identity operand must be a card instance"
    )
    val rightId = (right.value as? ResolvedReference.Card)?.id ?: return failure(
      EvaluationErrorCode.REFERENCE_TYPE_MISMATCH, "Second identity operand must be a card instance"
    )
    val leftReadable = valueEvaluator.ensureReadable(leftId, context)
    if (leftReadable is EvaluationResult.Failure) return leftReadable
    val rightReadable = valueEvaluator.ensureReadable(rightId, context)
    if (rightReadable is EvaluationResult.Failure) return rightReadable
    return when (relation) {
      "SAME" -> success(leftId == rightId)
      "DIFFERENT" -> success(leftId != rightId)
      else -> failure(EvaluationErrorCode.INVALID_EXPRESSION, "Unknown INSTANCE_IDENTITY_COMPARE relation '$relation'")
    }
  }

  private fun resolveColors(
    reference: Reference,
    context: EffectContext,
  ): EvaluationResult<Set<com.lucasalfare.floptcg.core.CardColor>> {
    val resolved = referenceResolver.resolve(reference, context)
    if (resolved !is EvaluationResult.Success) return resolved.asFailure()
    val properties = valueEvaluator.readProperty(resolved.value, PropertyName.COLOR, context)
    if (properties !is EvaluationResult.Success) return properties.asFailure()
    @Suppress("UNCHECKED_CAST") val colors = properties.value as? Set<com.lucasalfare.floptcg.core.CardColor>
      ?: return failure(EvaluationErrorCode.VALUE_TYPE_MISMATCH, "COLOR_SET_COMPARE requires card color sets")
    return success(colors)
  }

  private fun compare(
    actual: Any,
    expected: Any,
    operator: CompareOperator,
    property: PropertyName?,
  ): EvaluationResult<Boolean> {
    if (operator == CompareOperator.EQ && property in setOf(PropertyName.NAME, PropertyName.TYPE, PropertyName.COLOR)) {
      val contains = when (actual) {
        is Set<*> -> actual.any { item ->
          item == expected || item.toString() == expected.toString() || (item is Enum<*> && item.name == expected.toString())
        }

        else -> false
      }
      return success(contains)
    }

    val leftNumber = (actual as? Number)?.toLong()
    val rightNumber = (expected as? Number)?.toLong()
    if (leftNumber != null && rightNumber != null) {
      return success(
        when (operator) {
          CompareOperator.EQ -> leftNumber == rightNumber
          CompareOperator.GT -> leftNumber > rightNumber
          CompareOperator.GTE -> leftNumber >= rightNumber
          CompareOperator.LT -> leftNumber < rightNumber
          CompareOperator.LTE -> leftNumber <= rightNumber
          CompareOperator.INCLUSIVE_RANGE -> false
        }
      )
    }

    if (operator != CompareOperator.EQ) {
      return failure(EvaluationErrorCode.OPERATOR_NOT_SUPPORTED, "$operator requires numeric operands")
    }
    val equal = when {
      actual is Enum<*> && expected is String -> actual.name == expected
      actual is Enum<*> && expected is Enum<*> -> actual == expected
      actual is Set<*> && expected is Set<*> -> actual == expected
      else -> actual == expected
    }
    return success(equal)
  }
}
