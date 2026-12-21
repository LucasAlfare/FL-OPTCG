package com.lucasalfare.floptcg.fcl.decoder

import com.akuleshov7.ktoml.Toml
import com.lucasalfare.floptcg.fcl.model.CardDocument
import kotlinx.serialization.SerializationException
import kotlinx.serialization.decodeFromString

object CardDocumentDecoder {
  fun decode(documentId: String, tomlText: String): CardDocumentDecodeResult {
    return try {
      val document = Toml.decodeFromString<CardDocument>(tomlText)
      CardDocumentDecodeResult.Success(document)
    } catch (e: SerializationException) {
      CardDocumentDecodeResult.Failure(FclDecodingError(documentId, FclDecodingStage.DESERIALIZATION, e))
    } catch (e: Exception) {
      CardDocumentDecodeResult.Failure(FclDecodingError(documentId, FclDecodingStage.SYNTAX, e))
    }
  }
}