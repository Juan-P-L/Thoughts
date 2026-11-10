package com.thoughts.app.ai.download

/**
 * App-private file storage for model packs.
 *
 * The filesystem is the resume source of truth: `models/<fileName>.part` holds the in-flight body
 * and `models/<fileName>` exists only after size and SHA-256 verification. Every method that takes a
 * file name validates it as a single safe path segment.
 */
interface ModelPackFileStore {
  /** Usable bytes in the models directory. Advisory: other writers may race with this value. */
  fun usableSpaceBytes(): Long

  /** Current length of the partial file, or `0` when it does not exist. */
  fun partialSize(fileName: String): Long

  /** Current length of the final file, or `null` when it does not exist. */
  fun finalSize(fileName: String): Long?

  /**
   * Absolute path of the final (installed) file. The file is not created or validated here; a
   * loader must check existence and size before handing the path to a runtime.
   */
  fun finalPath(fileName: String): String

  /** Appends [bytes] to the partial file, creating it when needed. */
  fun append(fileName: String, bytes: ByteArray)

  /** Truncates the partial file to zero bytes. No-op when it does not exist. */
  fun truncatePartial(fileName: String)

  fun deletePartial(fileName: String)

  fun deleteFinal(fileName: String)

  /** Streams the partial file through SHA-256 and returns lowercase hex. */
  fun sha256OfPartial(fileName: String): String

  /** Streams the final file through SHA-256 and returns lowercase hex. */
  fun sha256OfFinal(fileName: String): String

  /**
   * Installs an already-verified partial file as the final file: fsync, replace any existing final,
   * then rename (falling back to a copy through `final.tmp` when rename is unavailable).
   */
  fun install(fileName: String)
}
