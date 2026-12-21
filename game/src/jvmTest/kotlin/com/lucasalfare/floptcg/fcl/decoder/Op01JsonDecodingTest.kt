package com.lucasalfare.floptcg.fcl.decoder

import java.io.File
import kotlin.test.Test
import kotlin.test.fail

class Op01JsonDecodingTest {

  @Test
  fun decodesAllOp01Jsons() {
    val op01Dir = resolveOp01JsonDir()
    println("[op01-json-decoding] resolved directory: ${op01Dir.absolutePath}")

    val expectedIds = (1..60).map { "OP01-${it.toString().padStart(3, '0')}" }
    val files = expectedIds.associateWith { File(op01Dir, "$it.json") }

    val missing = files.filterValues { !it.exists() }.keys.sorted()
    if (missing.isNotEmpty()) {
      println("[op01-json-decoding] missing (${missing.size}): ${missing.joinToString(", ")}")
    }

    val failures = mutableListOf<DecodeFailure>()
    var okCount = 0

    for ((id, file) in files) {
      if (!file.exists()) continue

      val text = file.readText()
      when (val result = CardDocumentDecoder.decode(file.name, text)) {
        is CardDocumentDecodeResult.Success -> {
          okCount++
          val card = result.document.card
          println("[op01-json-decoding] OK   $id  ${card.category}  ${card.name}")
          if (card.number != id) {
            println("[op01-json-decoding] WARN $id: card.number=${card.number} does not match filename")
          }
        }

        is CardDocumentDecodeResult.Failure -> {
          failures += DecodeFailure(id, result.error)
          println("[op01-json-decoding] FAIL $id")
          println("                         stage:  ${result.error.stage}")
          println("                         type:   ${result.error.original::class.qualifiedName}")
          println("                         msg:    ${result.error.original.message}")
          var cursor: Throwable? = result.error.original.cause
          var depth = 1
          while (cursor != null) {
            println("                         cause[$depth]: ${cursor::class.qualifiedName}: ${cursor.message}")
            cursor = cursor.cause
            depth++
          }
        }
      }
    }

    println("[op01-json-decoding] summary: $okCount ok, ${failures.size} decode failure(s), ${missing.size} missing")

    val problems = buildList {
      if (failures.isNotEmpty()) {
        add("${failures.size} file(s) failed to decode:")
        failures.forEach { (id, err) ->
          add("  - $id  [${err.stage}]  ${err.original::class.qualifiedName}: ${err.original.message}")
        }
      }
      if (missing.isNotEmpty()) {
        add("${missing.size} file(s) missing under ${op01Dir.absolutePath}:")
        add("  - ${missing.joinToString(", ")}")
      }
    }

    if (problems.isNotEmpty()) {
      fail(problems.joinToString("\n"))
    }
  }

  private fun resolveOp01JsonDir(): File {
    System.getProperty("floptcg.op01.json.dir")?.let { prop ->
      val f = File(prop)
      if (f.isDirectory) return f
      fail("floptcg.op01.json.dir is set to non-existent directory: ${f.absolutePath}")
    }

    val rel = "card-data/pos-llm-processing/sets/op-01-json"
    var cursor: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
    while (cursor != null) {
      val candidate = File(cursor, rel)
      if (candidate.isDirectory) return candidate
      cursor = cursor.parentFile
    }

    fail(
      "Could not locate $rel while walking up from user.dir=${System.getProperty("user.dir")}. " + "Run the conversion script first, or override with -Dfloptcg.op01.json.dir=/abs/path"
    )
  }

  private data class DecodeFailure(val id: String, val error: FclDecodingError)
}