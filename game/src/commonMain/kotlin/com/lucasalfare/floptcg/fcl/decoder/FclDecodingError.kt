package com.lucasalfare.floptcg.fcl.decoder

import com.lucasalfare.floptcg.core.GameError

enum class FclDecodingStage { SYNTAX, DESERIALIZATION }

class FclDecodingError(
  val documentId: String,
  val stage: FclDecodingStage,
  val original: Throwable,
) : GameError.CardDataError(
  "Failed to decode document '$documentId' at $stage: ${original::class.simpleName}: ${original.message}"
)