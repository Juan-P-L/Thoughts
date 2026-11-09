package com.thoughts.app.domain.model

/**
 * Observable state of the model-pack download engine.
 *
 * The engine publishes every transition and progress update to a conflated `StateFlow` and to a
 * `SharedFlow` of events so a caller can either render the latest state or collect the full
 * progress/retry history.
 */
sealed interface ModelPackDownloadStatus {
  /** Initial value before any session runs. */
  data object Idle : ModelPackDownloadStatus

  data class Downloading(
    val role: ModelPackRole,
    val bytesDownloaded: Long,
    val totalBytes: Long,
    val resumedFromBytes: Long,
    val attempt: Int,
  ) : ModelPackDownloadStatus

  data class Retrying(
    val role: ModelPackRole,
    val attempt: Int,
    val maxAttempts: Int,
    val reason: ModelPackDownloadFailure,
  ) : ModelPackDownloadStatus

  data class Verifying(
    val role: ModelPackRole,
    val totalBytes: Long,
  ) : ModelPackDownloadStatus

  data class Installed(
    val role: ModelPackRole,
    val pack: ModelPack,
  ) : ModelPackDownloadStatus

  data class AlreadyInstalled(
    val role: ModelPackRole,
    val pack: ModelPack,
  ) : ModelPackDownloadStatus

  data class Corrupt(
    val role: ModelPackRole,
    val reason: ModelPackDownloadFailure,
  ) : ModelPackDownloadStatus

  data class Failed(
    val role: ModelPackRole,
    val reason: ModelPackDownloadFailure,
    val partialBytes: Long,
  ) : ModelPackDownloadStatus

  data class Cancelled(
    val role: ModelPackRole,
    val partialBytes: Long,
  ) : ModelPackDownloadStatus

  data class BlockedInsufficientStorage(
    val role: ModelPackRole,
    val requiredBytes: Long,
    val availableBytes: Long,
  ) : ModelPackDownloadStatus

  data class NotConfigured(val role: ModelPackRole) : ModelPackDownloadStatus
}

/** Why a download, verification, or retry transition happened. */
sealed interface ModelPackDownloadFailure {
  data object Network : ModelPackDownloadFailure

  data class Http(val statusCode: Int) : ModelPackDownloadFailure

  data object ChecksumMismatch : ModelPackDownloadFailure

  data object SizeMismatch : ModelPackDownloadFailure

  data object TruncatedBody : ModelPackDownloadFailure

  data object InvalidResponse : ModelPackDownloadFailure

  data class Storage(val message: String) : ModelPackDownloadFailure
}
