package com.thoughts.app.ai.download

import android.content.Context
import com.thoughts.app.domain.model.isSafeModelPackFileName
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest

/**
 * [ModelPackFileStore] backed by a single app-private `models/` directory.
 *
 * Production uses `context.getExternalFilesDir("models")` and falls back to
 * `File(context.filesDir, "models")` when external app storage is unavailable. The directory is
 * created lazily on the first file operation, never at app startup.
 */
class FileModelPackFileStore(private val modelsDirectory: File) : ModelPackFileStore {

  override fun usableSpaceBytes(): Long = ensureDirectory().usableSpace

  override fun partialSize(fileName: String): Long = partialFile(fileName).let { if (it.exists()) it.length() else 0L }

  override fun finalSize(fileName: String): Long? = finalFile(fileName).let { if (it.exists()) it.length() else null }

  override fun finalPath(fileName: String): String = File(ensureDirectory(), validated(fileName)).absolutePath

  override fun append(fileName: String, bytes: ByteArray) {
    FileOutputStream(partialFile(fileName), true).use { output ->
      output.write(bytes)
      output.flush()
    }
  }

  override fun truncatePartial(fileName: String) {
    val partial = partialFile(fileName)
    if (partial.exists()) {
      FileOutputStream(partial, false).use { it.flush() }
    }
  }

  override fun deletePartial(fileName: String) {
    partialFile(fileName).delete()
  }

  override fun deleteFinal(fileName: String) {
    finalFile(fileName).delete()
  }

  override fun sha256OfPartial(fileName: String): String = sha256Of(partialFile(fileName))

  override fun sha256OfFinal(fileName: String): String = sha256Of(finalFile(fileName))

  override fun install(fileName: String) {
    val partial = partialFile(fileName)
    if (!partial.isFile) throw IOException("Partial model file is missing: $fileName")
    val final = finalFile(fileName)

    FileOutputStream(partial, true).use { output ->
      output.flush()
      output.fd.sync()
    }

    if (final.exists() && !final.delete()) {
      throw IOException("Could not replace installed model file: $fileName")
    }
    if (partial.renameTo(final)) return

    // Some filesystems refuse to rename over an existing path; fall back to a verified copy.
    val tmp = File(ensureDirectory(), "$fileName.tmp")
    partial.copyTo(tmp, overwrite = true)
    FileOutputStream(tmp, true).use { output ->
      output.flush()
      output.fd.sync()
    }
    if (final.exists() && !final.delete()) {
      throw IOException("Could not replace installed model file: $fileName")
    }
    if (!tmp.renameTo(final)) throw IOException("Could not install model file: $fileName")
    partial.delete()
  }

  private fun sha256Of(file: File): String {
    if (!file.isFile) throw IOException("Model file is missing: ${file.name}")
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
      val buffer = ByteArray(HASH_BUFFER_BYTES)
      while (true) {
        val read = input.read(buffer)
        if (read < 0) break
        if (read > 0) digest.update(buffer, 0, read)
      }
    }
    return digest.digest().joinToString(separator = "") { byte -> "%02x".format(byte) }
  }

  private fun partialFile(fileName: String): File = File(ensureDirectory(), "${validated(fileName)}.part")

  private fun finalFile(fileName: String): File = File(ensureDirectory(), validated(fileName))

  private fun validated(fileName: String): String {
    require(isSafeModelPackFileName(fileName)) { "Unsafe model pack file name: $fileName" }
    return fileName
  }

  private fun ensureDirectory(): File {
    if (!modelsDirectory.isDirectory && !modelsDirectory.mkdirs() && !modelsDirectory.isDirectory) {
      throw IOException("Could not create models directory: ${modelsDirectory.path}")
    }
    return modelsDirectory
  }

  companion object {
    private const val MODELS_DIR = "models"
    private const val HASH_BUFFER_BYTES = 64 * 1024

    /** Resolves the app-private models directory, preferring external app storage. */
    fun forContext(context: Context): FileModelPackFileStore {
      val external = context.getExternalFilesDir(MODELS_DIR)
      val directory = external ?: File(context.filesDir, MODELS_DIR)
      return FileModelPackFileStore(directory)
    }
  }
}
