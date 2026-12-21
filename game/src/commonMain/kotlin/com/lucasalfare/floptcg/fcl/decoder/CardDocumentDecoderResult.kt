package com.lucasalfare.floptcg.fcl.decoder

import com.lucasalfare.floptcg.fcl.model.CardDocument

sealed class CardDocumentDecodeResult {
  data class Success(val document: CardDocument) : CardDocumentDecodeResult()
  data class Failure(val error: FclDecodingError) : CardDocumentDecodeResult()
}