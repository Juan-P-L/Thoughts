package com.thoughts.app.ai.indexing

import java.io.File
import java.io.FileOutputStream

/** One durable full-run intent; unfinished runs may safely repeat already completed notes. */
interface ReindexCheckpoint {
  suspend fun pending(): Boolean
  suspend fun write(pending: Boolean)
}

class FileReindexCheckpoint(private val file: File) : ReindexCheckpoint {
  override suspend fun pending(): Boolean = file.exists()
  override suspend fun write(pending: Boolean) {
    if (pending) {
      file.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
      FileOutputStream(file).use { it.write(1); it.fd.sync() }
    } else if (file.exists()) {
      check(file.delete()) { "Could not clear rebuild intent" }
    }
  }
}

internal object NoReindexCheckpoint : ReindexCheckpoint {
  override suspend fun pending() = false
  override suspend fun write(pending: Boolean) = Unit
}
