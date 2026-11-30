package com.thoughts.app.ai.download

import com.thoughts.app.domain.download.ModelPackHttpClient
import com.thoughts.app.domain.download.ModelPackHttpRequest
import com.thoughts.app.domain.download.ModelPackHttpResponse
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackDownloadFailure
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.model.isConfigured
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.repository.ModelPackRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Backoff policy for transient download failures. */
data class RetryPolicy(
  val maxAttempts: Int = 3,
  val initialBackoffMillis: Long = 1_000,
  val multiplier: Double = 2.0,
  val maxBackoffMillis: Long = 8_000,
) {
  init {
    require(maxAttempts >= 1) { "maxAttempts must be at least 1" }
    require(initialBackoffMillis >= 0) { "initialBackoffMillis must not be negative" }
    require(multiplier >= 1.0) { "multiplier must be at least 1" }
    require(maxBackoffMillis >= 0) { "maxBackoffMillis must not be negative" }
  }

  /** Backoff before the retry that follows [attempt] (1-based). */
  fun delayFor(attempt: Int): Long {
    var delay = initialBackoffMillis.toDouble()
    repeat((attempt - 1).coerceAtLeast(0)) { delay *= multiplier }
    return delay.toLong().coerceAtMost(maxBackoffMillis).coerceAtLeast(0)
  }
}

/**
 * Resumable, verifiable model-pack download engine.
 *
 * One session at a time is serialized by an internal [Mutex]. The filesystem partial is the resume
 * source of truth: the engine never trusts in-memory progress after a retry, cancellation, or
 * process restart. A final file exists only after the exact size and SHA-256 match the pinned
 * manifest.
 */
@Singleton
class ModelPackDownloader @Inject constructor(
  private val manifest: List<PinnedModelPack>,
  private val httpClient: ModelPackHttpClient,
  private val fileStore: ModelPackFileStore,
  private val repository: ModelPackRepository,
  private val clock: () -> Long,
  private val retryPolicy: RetryPolicy,
) {
  private val mutex = Mutex()

  private val _status = MutableStateFlow<ModelPackDownloadStatus>(ModelPackDownloadStatus.Idle)
  val status: StateFlow<ModelPackDownloadStatus> = _status.asStateFlow()

  private val _events = MutableSharedFlow<ModelPackDownloadStatus>(
    extraBufferCapacity = EVENT_BUFFER,
    onBufferOverflow = BufferOverflow.DROP_OLDEST,
  )
  val events: SharedFlow<ModelPackDownloadStatus> = _events.asSharedFlow()

  /** Downloads, resumes, verifies, and installs [role], returning the terminal status. */
  suspend fun download(role: ModelPackRole): ModelPackDownloadStatus = mutex.withLock {
    val pinned = configuredEntry(role) ?: return emitOnly(ModelPackDownloadStatus.NotConfigured(role))
    try {
      runDownload(role, pinned)
    } catch (cancelled: CancellationException) {
      withContext(NonCancellable) { persistCancellation(role, pinned) }
      throw cancelled
    } catch (_: Exception) {
      // Persistence can fail at both the operation and its failure marker (for example ENOSPC).
      try { repository.upsert(pinned.toModelPack(ModelPackState.FAILED)) } catch (_: Exception) { }
      emitOnly(ModelPackDownloadStatus.Failed(role, ModelPackDownloadFailure.Storage("Local storage unavailable"), safePartialSize(pinned.fileName)))
    }
  }

  /**
   * Re-hashes the installed final file without network access. A match keeps/restores `INSTALLED`;
   * a mismatch or missing file deletes the final file and persists `CORRUPT`.
   */
  suspend fun verifyInstalled(role: ModelPackRole): ModelPackDownloadStatus = mutex.withLock {
    val pinned = configuredEntry(role) ?: return emitOnly(ModelPackDownloadStatus.NotConfigured(role))
    val persisted = repository.getByRole(role)
    val finalSize = safeFinalSize(pinned.fileName)
    if (finalSize == null || finalSize != pinned.sizeBytes) {
      if (finalSize != null) deleteQuietly { fileStore.deleteFinal(pinned.fileName) }
      repository.upsert(pinned.toModelPack(ModelPackState.CORRUPT))
      return emitOnly(ModelPackDownloadStatus.Corrupt(role, ModelPackDownloadFailure.SizeMismatch))
    }

    val hash = try {
      fileStore.sha256OfFinal(pinned.fileName)
    } catch (io: IOException) {
      deleteQuietly { fileStore.deleteFinal(pinned.fileName) }
      repository.upsert(pinned.toModelPack(ModelPackState.CORRUPT))
      return emitOnly(
        ModelPackDownloadStatus.Corrupt(
          role,
          ModelPackDownloadFailure.Storage(io.message ?: "hash failed"),
        ),
      )
    }
    kotlinx.coroutines.currentCoroutineContext().ensureActive()
    if (hash != pinned.sha256) {
      deleteQuietly { fileStore.deleteFinal(pinned.fileName) }
      repository.upsert(pinned.toModelPack(ModelPackState.CORRUPT))
      return emitOnly(ModelPackDownloadStatus.Corrupt(role, ModelPackDownloadFailure.ChecksumMismatch))
    }

    val installed = repository.upsert(
      pinned.toModelPack(ModelPackState.INSTALLED, persisted?.installedAt ?: clock()),
    )
    emitOnly(ModelPackDownloadStatus.Installed(role, installed))
  }

  private suspend fun runDownload(
    role: ModelPackRole,
    pinned: PinnedModelPack,
  ): ModelPackDownloadStatus {
    val persisted = repository.getByRole(role)
    val finalSize = safeFinalSize(pinned.fileName)
    if (persisted?.state == ModelPackState.INSTALLED && pinned.matchesInstalled(persisted) && finalSize == pinned.sizeBytes) {
      return emitOnly(ModelPackDownloadStatus.AlreadyInstalled(role, persisted))
    }
    if (finalSize != null) {
      adoptExistingFinal(role, pinned, persisted)?.let { return it }
    }

    var partial = safePartialSize(pinned.fileName)
    if (partial > pinned.sizeBytes) {
      deleteQuietly { fileStore.deletePartial(pinned.fileName) }
      partial = 0
    }
    val remaining = (pinned.sizeBytes - partial).coerceAtLeast(0)
    if (remaining > 0) {
      val available = safeUsableSpace()
      val required = remaining + SAFETY_MARGIN_BYTES
      if (available < required) {
        return emitOnly(ModelPackDownloadStatus.BlockedInsufficientStorage(role, required, available))
      }
    }

    repository.upsert(pinned.toModelPack(ModelPackState.DOWNLOADING))
    emit(
      ModelPackDownloadStatus.Downloading(
        role = role,
        bytesDownloaded = partial,
        totalBytes = pinned.sizeBytes,
        resumedFromBytes = partial,
        attempt = 1,
      ),
    )

    if (partial < pinned.sizeBytes) {
      var attempt = 1
      while (true) {
        val resumeFrom = safePartialSize(pinned.fileName)
        when (val outcome = performAttempt(role, pinned, attempt, resumeFrom)) {
          AttemptOutcome.ReadyToVerify -> break
          is AttemptOutcome.Terminal -> return outcome.status
          is AttemptOutcome.Retryable -> {
            val partialBytes = safePartialSize(pinned.fileName)
            if (attempt >= retryPolicy.maxAttempts) {
              return fail(role, pinned, outcome.reason, partialBytes)
            }
            emit(ModelPackDownloadStatus.Retrying(role, attempt + 1, retryPolicy.maxAttempts, outcome.reason))
            delay(retryPolicy.delayFor(attempt))
            attempt += 1
            if (safePartialSize(pinned.fileName) >= pinned.sizeBytes) break
          }
        }
      }
    }

    return verifyAndInstall(role, pinned)
  }

  /** Hashes an unverified leftover final file; adopts it on a match and deletes it on a mismatch. */
  private suspend fun adoptExistingFinal(
    role: ModelPackRole,
    pinned: PinnedModelPack,
    persisted: ModelPack?,
  ): ModelPackDownloadStatus? {
    if (finalSizeMatches(pinned)) {
      emit(ModelPackDownloadStatus.Verifying(role, pinned.sizeBytes))
      val hash = runCatching { fileStore.sha256OfFinal(pinned.fileName) }.getOrNull()
      if (hash == pinned.sha256) {
        val saved = repository.upsert(
          pinned.toModelPack(ModelPackState.INSTALLED, persisted?.installedAt ?: clock()),
        )
        return emitOnly(ModelPackDownloadStatus.AlreadyInstalled(role, saved))
      }
    }
    deleteQuietly { fileStore.deleteFinal(pinned.fileName) }
    return null
  }

  private suspend fun performAttempt(
    role: ModelPackRole,
    pinned: PinnedModelPack,
    attempt: Int,
    resumeFrom: Long,
  ): AttemptOutcome {
    val response: ModelPackHttpResponse = try {
      httpClient.execute(
        ModelPackHttpRequest(
          url = pinned.sourceUrl,
          rangeStart = resumeFrom.takeIf { it > 0 },
        ),
      )
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (io: IOException) {
      return AttemptOutcome.Retryable(ModelPackDownloadFailure.Network)
    } catch (error: Exception) {
      return AttemptOutcome.Retryable(ModelPackDownloadFailure.Network)
    }

    return when (response.statusCode) {
      200 -> {
        val declared = response.contentLength
        if (declared != null && declared != pinned.sizeBytes) {
          discardResponseBody(response)
          return AttemptOutcome.Terminal(corrupt(role, pinned, ModelPackDownloadFailure.SizeMismatch))
        }
        if (resumeFrom > 0) {
          try {
            fileStore.truncatePartial(pinned.fileName)
          } catch (io: IOException) {
            return AttemptOutcome.Terminal(
              fail(
                role,
                pinned,
                ModelPackDownloadFailure.Storage(io.message ?: "truncate failed"),
                safePartialSize(pinned.fileName),
              ),
            )
          }
        }
        writeBody(
          role = role,
          pinned = pinned,
          response = response,
          attempt = attempt,
          startFrom = 0,
          resumedFromBytes = if (resumeFrom > 0) 0 else resumeFrom,
        )
      }

      206 -> {
        val total = response.totalBytes
        if (total != null && total != pinned.sizeBytes) {
          discardResponseBody(response)
          return AttemptOutcome.Terminal(corrupt(role, pinned, ModelPackDownloadFailure.SizeMismatch))
        }
        val start = response.rangeStart
        if (start == null || total == null || start != resumeFrom) {
          discardResponseBody(response)
          return AttemptOutcome.Retryable(ModelPackDownloadFailure.InvalidResponse)
        }
        writeBody(
          role = role,
          pinned = pinned,
          response = response,
          attempt = attempt,
          startFrom = start,
          resumedFromBytes = resumeFrom,
        )
      }

      416 -> {
        if (resumeFrom == pinned.sizeBytes) {
          AttemptOutcome.ReadyToVerify
        } else {
          deleteQuietly { fileStore.deletePartial(pinned.fileName) }
          AttemptOutcome.Retryable(ModelPackDownloadFailure.Http(416))
        }
      }

      else ->
        if (isTransientHttpStatus(response.statusCode)) {
          AttemptOutcome.Retryable(ModelPackDownloadFailure.Http(response.statusCode))
        } else {
          val partialBytes = safePartialSize(pinned.fileName)
          AttemptOutcome.Terminal(
            fail(
              role,
              pinned,
              ModelPackDownloadFailure.Http(response.statusCode),
              partialBytes,
            ),
          )
        }
    }
  }

  private suspend fun writeBody(
    role: ModelPackRole,
    pinned: PinnedModelPack,
    response: ModelPackHttpResponse,
    attempt: Int,
    startFrom: Long,
    resumedFromBytes: Long,
  ): AttemptOutcome {
    var written = startFrom
    try {
      response.body.collect { chunk ->
        if (chunk.isEmpty()) return@collect
        if (written + chunk.size > pinned.sizeBytes) throw SizeMismatchMarker()
        try {
          fileStore.append(pinned.fileName, chunk)
        } catch (io: IOException) {
          throw StorageMarker(io)
        }
        written += chunk.size
        emit(
          ModelPackDownloadStatus.Downloading(
            role = role,
            bytesDownloaded = written,
            totalBytes = pinned.sizeBytes,
            resumedFromBytes = resumedFromBytes,
            attempt = attempt,
          ),
        )
      }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (mismatch: SizeMismatchMarker) {
      return AttemptOutcome.Terminal(corrupt(role, pinned, ModelPackDownloadFailure.SizeMismatch))
    } catch (storage: StorageMarker) {
      return AttemptOutcome.Terminal(
        fail(
          role,
          pinned,
          ModelPackDownloadFailure.Storage(storage.message ?: "write failed"),
          safePartialSize(pinned.fileName),
        ),
      )
    } catch (io: IOException) {
      return AttemptOutcome.Retryable(ModelPackDownloadFailure.Network)
    } catch (error: Exception) {
      return AttemptOutcome.Retryable(ModelPackDownloadFailure.Network)
    }

    if (written >= pinned.sizeBytes) return AttemptOutcome.ReadyToVerify
    return AttemptOutcome.Retryable(ModelPackDownloadFailure.TruncatedBody)
  }

  /**
   * Consumes at most one body chunk so a production connection's `finally` block disconnects it
   * before the engine returns a terminal status without reading the body.
   */
  private suspend fun discardResponseBody(response: ModelPackHttpResponse) {
    try {
      response.body.collect { throw DiscardBodyMarker() }
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: DiscardBodyMarker) {
      // Expected: cancelling the flow upstream runs its cleanup.
    } catch (_: IOException) {
      // The connection is already unusable; nothing else to release here.
    }
  }

  private suspend fun verifyAndInstall(
    role: ModelPackRole,
    pinned: PinnedModelPack,
  ): ModelPackDownloadStatus {
    repository.upsert(pinned.toModelPack(ModelPackState.VERIFYING))
    emit(ModelPackDownloadStatus.Verifying(role, pinned.sizeBytes))

    val partial = safePartialSize(pinned.fileName)
    if (partial != pinned.sizeBytes) {
      return corrupt(role, pinned, ModelPackDownloadFailure.SizeMismatch)
    }
    val hash = try {
      fileStore.sha256OfPartial(pinned.fileName)
    } catch (io: IOException) {
      return fail(
        role,
        pinned,
        ModelPackDownloadFailure.Storage(io.message ?: "hash failed"),
        partial,
      )
    }
    kotlinx.coroutines.currentCoroutineContext().ensureActive()
    if (hash != pinned.sha256) {
      return corrupt(role, pinned, ModelPackDownloadFailure.ChecksumMismatch)
    }
    try {
      fileStore.install(pinned.fileName)
    } catch (io: IOException) {
      return fail(
        role,
        pinned,
        ModelPackDownloadFailure.Storage(io.message ?: "install failed"),
        partial,
      )
    }

    val installed = repository.upsert(pinned.toModelPack(ModelPackState.INSTALLED, clock()))
    val status = ModelPackDownloadStatus.Installed(role, installed)
    emit(status)
    return status
  }

  private suspend fun corrupt(
    role: ModelPackRole,
    pinned: PinnedModelPack,
    reason: ModelPackDownloadFailure,
  ): ModelPackDownloadStatus {
    deleteQuietly { fileStore.deletePartial(pinned.fileName) }
    repository.upsert(pinned.toModelPack(ModelPackState.CORRUPT))
    val status = ModelPackDownloadStatus.Corrupt(role, reason)
    emit(status)
    return status
  }

  private suspend fun fail(
    role: ModelPackRole,
    pinned: PinnedModelPack,
    reason: ModelPackDownloadFailure,
    partialBytes: Long,
  ): ModelPackDownloadStatus {
    repository.upsert(pinned.toModelPack(ModelPackState.FAILED))
    val status = ModelPackDownloadStatus.Failed(role, reason, partialBytes)
    emit(status)
    return status
  }

  private suspend fun persistCancellation(role: ModelPackRole, pinned: PinnedModelPack) {
    val partial = safePartialSize(pinned.fileName)
    val persisted = runCatching { repository.getByRole(role) }.getOrNull()
    val keepInstalled =
      persisted?.state == ModelPackState.INSTALLED && safeFinalSize(pinned.fileName) == pinned.sizeBytes
    if (!keepInstalled) {
      runCatching { repository.upsert(pinned.toModelPack(ModelPackState.ABSENT)) }
    }
    emit(ModelPackDownloadStatus.Cancelled(role, partial))
  }

  private suspend fun emit(status: ModelPackDownloadStatus) {
    _status.value = status
    _events.emit(status)
  }

  private suspend fun emitOnly(status: ModelPackDownloadStatus): ModelPackDownloadStatus {
    emit(status)
    return status
  }

  private fun configuredEntry(role: ModelPackRole): PinnedModelPack? =
    manifest.firstOrNull { it.role == role }?.takeIf { it.isConfigured() }

  private fun finalSizeMatches(pinned: PinnedModelPack): Boolean =
    safeFinalSize(pinned.fileName) == pinned.sizeBytes

  private fun safePartialSize(fileName: String): Long =
    runCatching { fileStore.partialSize(fileName) }.getOrDefault(0L)

  private fun safeFinalSize(fileName: String): Long? =
    runCatching { fileStore.finalSize(fileName) }.getOrNull()

  private fun safeUsableSpace(): Long =
    runCatching { fileStore.usableSpaceBytes() }.getOrDefault(0L)

  private inline fun deleteQuietly(block: () -> Unit) {
    runCatching(block)
  }

  private sealed interface AttemptOutcome {
    data object ReadyToVerify : AttemptOutcome

    data class Retryable(val reason: ModelPackDownloadFailure) : AttemptOutcome

    data class Terminal(val status: ModelPackDownloadStatus) : AttemptOutcome
  }

  private class SizeMismatchMarker : Exception()

  private class StorageMarker(cause: IOException) : Exception(cause.message, cause)

  private class DiscardBodyMarker : Exception()

  companion object {
    /** Extra space kept free beyond the remaining body so a verify/install cannot fill the disk. */
    const val SAFETY_MARGIN_BYTES: Long = 64L * 1024 * 1024

    private const val EVENT_BUFFER = 64
  }
}
