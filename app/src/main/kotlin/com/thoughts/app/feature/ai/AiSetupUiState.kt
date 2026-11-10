package com.thoughts.app.feature.ai

import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiReadinessSnapshot
import com.thoughts.app.domain.setup.CapabilityReadiness
import com.thoughts.app.domain.setup.EngineWarmupFailure
import com.thoughts.app.domain.setup.EngineWarmupPhase

/** UI view of one model pack row. */
enum class ModelPackRowStatus {
  NOT_DOWNLOADED,
  WAITING,
  DOWNLOADING,
  RETRYING,
  VERIFYING,
  INSTALLED,
  FAILED,
  NEEDS_REDOWNLOAD,
}

/** Immutable presentation state for one pack row. */
data class ModelPackRowUiState(
  val role: ModelPackRole,
  val version: String,
  val sizeBytes: Long,
  val status: ModelPackRowStatus,
  val bytesDownloaded: Long = 0,
  val percent: Int? = null,
) {
  val progressFraction: Float?
    get() = percent?.let { it / 100f }
}

/** Localized-error inputs for the setup banner. */
sealed interface AiSetupError {
  data class Storage(val requiredBytes: Long, val availableBytes: Long) : AiSetupError

  data object DownloadFailed : AiSetupError
}

/** Gate state shared by the Transform and Ask AI surfaces. */
data class AiGateState(
  val capability: AiCapability,
  val capabilityReadiness: CapabilityReadiness,
  val warmup: EngineWarmupPhase,
) {
  /** The gate is hidden only when the capability is ready and the handshake is `Warm`. */
  val isVisible: Boolean
    get() = !capabilityReadiness.isReady || warmup !is EngineWarmupPhase.Warm

  val actionEnabled: Boolean
    get() = capabilityReadiness.isReady && warmup is EngineWarmupPhase.Warm

  val isWarming: Boolean
    get() =
      capabilityReadiness.isReady &&
        (warmup is EngineWarmupPhase.Cold || warmup is EngineWarmupPhase.Warming)

  val failure: EngineWarmupFailure?
    get() = (warmup as? EngineWarmupPhase.Failed)?.reason
}

/** Single immutable state rendered by the setup screen and the readiness summaries. */
data class AiSetupUiState(
  val readiness: AiReadinessSnapshot,
  val packs: List<ModelPackRowUiState>,
  val licenseAccepted: Boolean,
  val licenseChecked: Boolean,
  val downloadStatus: ModelPackDownloadStatus,
  val sessionActive: Boolean,
  val transformWarmup: EngineWarmupPhase,
  val askWarmup: EngineWarmupPhase,
  val error: AiSetupError?,
) {
  val allPacksInstalled: Boolean
    get() = packs.isNotEmpty() && packs.all { it.status == ModelPackRowStatus.INSTALLED }

  /** Total bytes still to download, from the compiled pins. */
  val downloadSizeBytes: Long
    get() = packs.filter { it.status != ModelPackRowStatus.INSTALLED }.sumOf { it.sizeBytes }

  val canDownload: Boolean
    get() =
      !sessionActive &&
        !allPacksInstalled &&
        (licenseAccepted || licenseChecked)

  val isEngineWarming: Boolean
    get() =
      transformWarmup is EngineWarmupPhase.Warming || askWarmup is EngineWarmupPhase.Warming

  val engineFailed: Boolean
    get() =
      transformWarmup is EngineWarmupPhase.Failed || askWarmup is EngineWarmupPhase.Failed

  val transformGate: AiGateState
    get() = AiGateState(AiCapability.TRANSFORM, readiness.transform, transformWarmup)

  val askGate: AiGateState
    get() = AiGateState(AiCapability.ASK, readiness.ask, askWarmup)
}

/** Builds the pack rows from the compiled pins, the observed rows, and the live session status. */
fun buildModelPackRows(
  pinnedPacks: List<PinnedModelPack>,
  readiness: AiReadinessSnapshot,
  status: ModelPackDownloadStatus,
  sessionActive: Boolean,
): List<ModelPackRowUiState> {
  val roles = listOf(ModelPackRole.LLM, ModelPackRole.EMBEDDING)
  val statusRole =
    when (status) {
      is ModelPackDownloadStatus.Downloading -> status.role
      is ModelPackDownloadStatus.Retrying -> status.role
      is ModelPackDownloadStatus.Verifying -> status.role
      is ModelPackDownloadStatus.Installed -> status.role
      is ModelPackDownloadStatus.AlreadyInstalled -> status.role
      is ModelPackDownloadStatus.Corrupt -> status.role
      is ModelPackDownloadStatus.Failed -> status.role
      is ModelPackDownloadStatus.Cancelled -> status.role
      is ModelPackDownloadStatus.BlockedInsufficientStorage -> status.role
      is ModelPackDownloadStatus.NotConfigured -> status.role
      ModelPackDownloadStatus.Idle -> null
    }

  return roles.map { role ->
    val pinned = pinnedPacks.firstOrNull { it.role == role }
    val pack = if (role == ModelPackRole.LLM) readiness.llmPack else readiness.embeddingPack
    val version = pinned?.version ?: pack?.version.orEmpty()
    val sizeBytes = pinned?.sizeBytes ?: pack?.sizeBytes ?: 0L
    val base =
      when (pack?.state) {
        ModelPackState.INSTALLED -> ModelPackRowStatus.INSTALLED
        ModelPackState.CORRUPT -> ModelPackRowStatus.NEEDS_REDOWNLOAD
        ModelPackState.FAILED -> ModelPackRowStatus.FAILED
        ModelPackState.DOWNLOADING -> ModelPackRowStatus.DOWNLOADING
        ModelPackState.VERIFYING -> ModelPackRowStatus.VERIFYING
        ModelPackState.ABSENT, null -> ModelPackRowStatus.NOT_DOWNLOADED
      }

    val row =
      ModelPackRowUiState(
        role = role,
        version = version,
        sizeBytes = sizeBytes,
        status = base,
      )

    if (statusRole == role) {
      when (status) {
        is ModelPackDownloadStatus.Downloading ->
          row.copy(
            status = ModelPackRowStatus.DOWNLOADING,
            bytesDownloaded = status.bytesDownloaded,
            percent = percent(status.bytesDownloaded, status.totalBytes),
          )
        is ModelPackDownloadStatus.Retrying -> row.copy(status = ModelPackRowStatus.RETRYING)
        is ModelPackDownloadStatus.Verifying -> row.copy(status = ModelPackRowStatus.VERIFYING)
        is ModelPackDownloadStatus.Installed -> row.copy(status = ModelPackRowStatus.INSTALLED)
        is ModelPackDownloadStatus.AlreadyInstalled ->
          row.copy(status = ModelPackRowStatus.INSTALLED)
        is ModelPackDownloadStatus.Corrupt ->
          row.copy(status = ModelPackRowStatus.NEEDS_REDOWNLOAD)
        is ModelPackDownloadStatus.Failed -> row.copy(status = ModelPackRowStatus.FAILED)
        is ModelPackDownloadStatus.Cancelled -> row.copy(status = ModelPackRowStatus.NOT_DOWNLOADED)
        is ModelPackDownloadStatus.BlockedInsufficientStorage ->
          row.copy(status = ModelPackRowStatus.NOT_DOWNLOADED)
        is ModelPackDownloadStatus.NotConfigured -> row.copy(status = ModelPackRowStatus.FAILED)
        ModelPackDownloadStatus.Idle -> row
      }
    } else if (sessionActive && row.status != ModelPackRowStatus.INSTALLED) {
      row.copy(status = ModelPackRowStatus.WAITING)
    } else {
      row
    }
  }
}

/** Localized-error derivation for the setup banner. */
fun aiSetupError(
  status: ModelPackDownloadStatus,
  readiness: AiReadinessSnapshot,
  packs: List<ModelPackRowUiState>,
): AiSetupError? {
  if (status is ModelPackDownloadStatus.BlockedInsufficientStorage) {
    return AiSetupError.Storage(status.requiredBytes, status.availableBytes)
  }
  val sessionFailure =
    status is ModelPackDownloadStatus.Failed ||
      status is ModelPackDownloadStatus.Corrupt ||
      status is ModelPackDownloadStatus.NotConfigured
  val persistedFailure =
    readiness.llmPack?.state == ModelPackState.CORRUPT ||
      readiness.llmPack?.state == ModelPackState.FAILED ||
      readiness.embeddingPack?.state == ModelPackState.CORRUPT ||
      readiness.embeddingPack?.state == ModelPackState.FAILED
  val needsRedownload = packs.any { it.status == ModelPackRowStatus.NEEDS_REDOWNLOAD }
  return when {
    allInstalled(packs) -> null
    sessionFailure || persistedFailure || needsRedownload -> AiSetupError.DownloadFailed
    else -> null
  }
}

internal fun allInstalled(packs: List<ModelPackRowUiState>): Boolean =
  packs.isNotEmpty() && packs.all { it.status == ModelPackRowStatus.INSTALLED }

private fun percent(bytesDownloaded: Long, totalBytes: Long): Int? =
  if (totalBytes <= 0L) null
  else ((bytesDownloaded.coerceAtLeast(0L) * 100L) / totalBytes).toInt().coerceIn(0, 100)
