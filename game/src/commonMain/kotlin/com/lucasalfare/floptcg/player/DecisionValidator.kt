package com.lucasalfare.floptcg.player

sealed class DecisionValidationResult {
  object Valid : DecisionValidationResult()
  data class Invalid(val reason: String) : DecisionValidationResult()
}

object DecisionValidator {
  fun validate(request: DecisionRequest, decision: PlayerDecision): DecisionValidationResult {
    if (decision.requestId != request.decisionId) {
      return DecisionValidationResult.Invalid("stale_request_id")
    }
    if (decision.player != request.recipient) {
      return DecisionValidationResult.Invalid("wrong_player")
    }
    return validatePayload(request.content, decision.payload)
  }

  private fun validatePayload(
    content: DecisionRequestContent,
    payload: DecisionPayload,
  ): DecisionValidationResult = when (content) {
    is DecisionRequestContent.SelectCards -> validateCardSelection(content, payload)
    is DecisionRequestContent.SelectDons -> validateDonSelection(content, payload)
    is DecisionRequestContent.ChooseQuantity -> validateQuantity(content, payload)
    is DecisionRequestContent.ChooseMode -> validateMode(content, payload)
    is DecisionRequestContent.OptionalResolution -> validateAcceptDecline(payload)
    is DecisionRequestContent.OptionalPayment -> validateAcceptDecline(payload)
    is DecisionRequestContent.ReplacementDecision -> validateAcceptDecline(payload)
    is DecisionRequestContent.OrderItems -> validateOrder(content, payload)
    is DecisionRequestContent.PreGame -> validatePreGame(content, payload)
  }

  private fun validateCardSelection(
    content: DecisionRequestContent.SelectCards,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.CardSelection) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (payload.cardIds.size < content.minCount) {
      return DecisionValidationResult.Invalid("below_min_count")
    }
    if (payload.cardIds.size > content.maxCount) {
      return DecisionValidationResult.Invalid("above_max_count")
    }
    if (payload.cardIds.toSet().size != payload.cardIds.size) {
      return DecisionValidationResult.Invalid("duplicate_selection")
    }
    val optionSet = content.options.toSet()
    if (payload.cardIds.any { it !in optionSet }) {
      return DecisionValidationResult.Invalid("card_not_in_options")
    }
    return DecisionValidationResult.Valid
  }

  private fun validateDonSelection(
    content: DecisionRequestContent.SelectDons,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.DonSelection) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (payload.donIds.size < content.minCount) {
      return DecisionValidationResult.Invalid("below_min_count")
    }
    if (payload.donIds.size > content.maxCount) {
      return DecisionValidationResult.Invalid("above_max_count")
    }
    if (payload.donIds.toSet().size != payload.donIds.size) {
      return DecisionValidationResult.Invalid("duplicate_selection")
    }
    val optionSet = content.options.toSet()
    if (payload.donIds.any { it !in optionSet }) {
      return DecisionValidationResult.Invalid("don_not_in_options")
    }
    return DecisionValidationResult.Valid
  }

  private fun validateQuantity(
    content: DecisionRequestContent.ChooseQuantity,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.QuantityChoice) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (payload.value < content.minValue || payload.value > content.maxValue) {
      return DecisionValidationResult.Invalid("quantity_out_of_range")
    }
    return DecisionValidationResult.Valid
  }

  private fun validateMode(
    content: DecisionRequestContent.ChooseMode,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.ModeChoice) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (content.options.none { it.id == payload.optionId }) {
      return DecisionValidationResult.Invalid("unknown_mode_option")
    }
    return DecisionValidationResult.Valid
  }

  private fun validateAcceptDecline(payload: DecisionPayload): DecisionValidationResult {
    if (payload !is DecisionPayload.AcceptOrDecline) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    return DecisionValidationResult.Valid
  }

  private fun validateOrder(
    content: DecisionRequestContent.OrderItems,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.OrderedItems) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (payload.items.size != content.items.size) {
      return DecisionValidationResult.Invalid("order_size_mismatch")
    }
    if (payload.items.toSet() != content.items.toSet()) {
      return DecisionValidationResult.Invalid("order_not_permutation")
    }
    return DecisionValidationResult.Valid
  }

  private fun validatePreGame(
    content: DecisionRequestContent.PreGame,
    payload: DecisionPayload,
  ): DecisionValidationResult {
    if (payload !is DecisionPayload.PreGameChoice) {
      return DecisionValidationResult.Invalid("wrong_payload_type")
    }
    if (content.options.none { it.id == payload.optionId }) {
      return DecisionValidationResult.Invalid("unknown_pregame_option")
    }
    return DecisionValidationResult.Valid
  }
}