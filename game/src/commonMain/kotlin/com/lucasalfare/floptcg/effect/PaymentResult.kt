package com.lucasalfare.floptcg.effect

import com.lucasalfare.floptcg.core.CardInstanceId
import com.lucasalfare.floptcg.core.DonInstanceId
import com.lucasalfare.floptcg.core.PlayerId
import com.lucasalfare.floptcg.event.GameEvent
import com.lucasalfare.floptcg.fcl.model.PaymentKind
import com.lucasalfare.floptcg.player.DecisionRequest
import com.lucasalfare.floptcg.rules.CardMovement
import com.lucasalfare.floptcg.state.GameState

sealed interface PaymentPreparationResult {
  data class Ready(val frame: PaymentFrame) : PaymentPreparationResult

  data class ImpossibleBeforeActivation(
    val paymentIndex: Int,
    val reason: String,
  ) : PaymentPreparationResult

  data class Invalid(val reason: String) : PaymentPreparationResult
}

class PaymentReceipt internal constructor(
  val paymentIndex: Int,
  val kind: PaymentKind,
  val payer: PlayerId,
  val requestedQuantity: Int,
  val paidQuantity: Int,
  internal val selectedCards: List<CardInstanceId> = emptyList(),
  internal val selectedDons: List<DonInstanceId> = emptyList(),
  internal val movedCards: List<CardMovement> = emptyList(),
) {
  internal fun withPaymentIndex(index: Int) = PaymentReceipt(
    paymentIndex = index,
    kind = kind,
    payer = payer,
    requestedQuantity = requestedQuantity,
    paidQuantity = paidQuantity,
    selectedCards = selectedCards,
    selectedDons = selectedDons,
    movedCards = movedCards,
  )
}

class PaymentFrame internal constructor(
  internal val preparedPayments: List<PreparedPayment>,
  internal val effectContext: EffectContext,
  internal val paymentIndex: Int,
  internal val pendingDecision: PendingPaymentDecision?,
  internal val acceptedOptionalPayments: Set<Int>,
  internal val receipts: List<PaymentReceipt>,
  val activationAlreadyOccurred: Boolean,
  internal val terminal: Boolean,
) {
  val nextPaymentIndex: Int
    get() = paymentIndex

  val completedPayments: List<PaymentReceipt>
    get() = receipts

  val pendingRequest: DecisionRequest?
    get() = pendingDecision?.request
}

sealed interface PaymentResult {
  val state: GameState
  val frame: PaymentFrame
  val events: List<GameEvent>

  data class Completed(
    override val state: GameState,
    override val frame: PaymentFrame,
    override val events: List<GameEvent>,
  ) : PaymentResult

  data class AwaitingDecision(
    override val state: GameState,
    override val frame: PaymentFrame,
    val request: DecisionRequest,
    override val events: List<GameEvent>,
  ) : PaymentResult

  data class Declined(
    override val state: GameState,
    override val frame: PaymentFrame,
    val paymentIndex: Int,
    override val events: List<GameEvent>,
  ) : PaymentResult

  data class BecameImpossible(
    override val state: GameState,
    override val frame: PaymentFrame,
    val paymentIndex: Int,
    val reason: String,
    override val events: List<GameEvent>,
  ) : PaymentResult

  data class ImpossibleBeforeActivation(
    override val state: GameState,
    override val frame: PaymentFrame,
    val paymentIndex: Int,
    val reason: String,
    override val events: List<GameEvent>,
  ) : PaymentResult

  data class Invalid(
    override val state: GameState,
    override val frame: PaymentFrame,
    val reason: String,
    override val events: List<GameEvent>,
  ) : PaymentResult
}
