package com.thoughts.app.domain.backup

import java.io.InputStream
import java.io.OutputStream

data class BackupImportResult(val restoredNotes: Int, val restoredTags: Int)

/** Portable same-device backup boundary. Implementations consume and close the provided streams. */
interface BackupRepository {
  suspend fun exportTo(output: OutputStream)
  suspend fun importFrom(input: InputStream): BackupImportResult
}
