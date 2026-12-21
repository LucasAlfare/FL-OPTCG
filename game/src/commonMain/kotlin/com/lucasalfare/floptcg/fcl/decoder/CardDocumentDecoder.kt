package com.lucasalfare.floptcg.fcl.decoder

import com.lucasalfare.floptcg.fcl.model.CardDocument
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

object CardDocumentDecoder {
  private val json = Json

  fun decode(documentId: String, text: String): CardDocumentDecodeResult {
    return try {
      val document = json.decodeFromString<CardDocument>(text)
      CardDocumentDecodeResult.Success(document)
    } catch (e: SerializationException) {
      CardDocumentDecodeResult.Failure(
        FclDecodingError(documentId, FclDecodingStage.DESERIALIZATION, e)
      )
    } catch (e: Exception) {
      CardDocumentDecodeResult.Failure(
        FclDecodingError(documentId, FclDecodingStage.SYNTAX, e)
      )
    }
  }
}