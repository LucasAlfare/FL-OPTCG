package com.lucasalfare.floptcg.card

import java.nio.file.Files
import java.nio.file.Path

object CardDirectoryLoader {
  fun load(directory: Path): CardLoadReport {
    require(Files.isDirectory(directory)) { "Not a directory: $directory" }
    val files = Files.list(directory).use { stream ->
      stream.filter { Files.isRegularFile(it) && it.fileName.toString().endsWith(".json") }.toList()
    }
    val sorted = files.sortedBy { it.fileName.toString() }
    val inputs = sorted.map { DocumentInput(it.fileName.toString(), Files.readString(it)) }
    return CardLoader.load(inputs)
  }
}