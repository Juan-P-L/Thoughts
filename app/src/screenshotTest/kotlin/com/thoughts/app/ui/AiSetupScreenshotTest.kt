package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.ModelPackDownloadFailure
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiReadinessSnapshot
import com.thoughts.app.domain.setup.EngineWarmupPhase
import com.thoughts.app.domain.setup.deriveAiReadiness
import com.thoughts.app.feature.ai.AiGateState
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.feature.ai.aiSetupError
import com.thoughts.app.feature.ai.buildModelPackRows
import com.thoughts.app.feature.transform.TransformSelectionUiState
import com.thoughts.app.ui.ai.AiSetupScreen
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.TransformScreen

private const val WIDTH_DP = 400
private const val HEIGHT_DP = 800
private const val NARROW_WIDTH_DP = 320
private const val NARROW_HEIGHT_DP = 640
private const val NOW = 1_700_000_000_000L

@PreviewTest
@Preview(name = "ai-setup-notes-only", showBackground = true, widthDp = WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
fun AiSetupNotesOnlyPreview() {
  ThoughtsTheme { AiSetupScreenPreview(state = state(notesOnlySnapshot())) }
}

@PreviewTest
@Preview(
  name = "ai-setup-downloading",
  showBackground = true,
  widthDp = WIDTH_DP,
  heightDp = HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_NO,
)
@Composable
fun AiSetupDownloadingPreview() {
  ThoughtsTheme {
    AiSetupScreenPreview(
      state =
        state(
          snapshot = notesOnlySnapshot(),
          status =
            ModelPackDownloadStatus.Downloading(
              role = ModelPackRole.LLM,
              bytesDownloaded = 240_000_000L,
              totalBytes = 584_417_280L,
              resumedFromBytes = 0L,
              attempt = 1,
            ),
          sessionActive = true,
          licenseAccepted = true,
        ),
    )
  }
}

@PreviewTest
@Preview(name = "ai-setup-failed", showBackground = true, widthDp = WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
fun AiSetupFailedPreview() {
  ThoughtsTheme {
    AiSetupScreenPreview(
      state =
        state(
          snapshot = notesOnlySnapshot(),
          status =
            ModelPackDownloadStatus.Corrupt(
              role = ModelPackRole.LLM,
              reason = ModelPackDownloadFailure.ChecksumMismatch,
            ),
          licenseAccepted = true,
        ),
    )
  }
}

@PreviewTest
@Preview(name = "ai-setup-degraded", showBackground = true, widthDp = WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
fun AiSetupDegradedPreview() {
  ThoughtsTheme {
    AiSetupScreenPreview(state = state(installedWithoutIndexSnapshot(), licenseAccepted = true))
  }
}

@PreviewTest
@Preview(name = "ai-setup-ready", showBackground = true, widthDp = WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
fun AiSetupReadyPreview() {
  ThoughtsTheme {
    AiSetupScreenPreview(state = state(installedSnapshot(), licenseAccepted = true))
  }
}

@PreviewTest
@Preview(
  name = "ai-setup-320dp-1-3x",
  showBackground = true,
  widthDp = NARROW_WIDTH_DP,
  heightDp = NARROW_HEIGHT_DP,
  fontScale = 1.3f,
)
@Composable
fun AiSetupNarrowLargeFontPreview() {
  ThoughtsTheme { AiSetupScreenPreview(state = state(notesOnlySnapshot(), licenseChecked = true)) }
}

@PreviewTest
@Preview(name = "transform-warming", showBackground = true, widthDp = WIDTH_DP, heightDp = HEIGHT_DP)
@Composable
fun TransformWarmingPreview() {
  val snapshot = installedSnapshot()
  ThoughtsTheme {
    TransformScreen(
      state = TransformSelectionUiState(isLoading = false),
      gate =
        AiGateState(
          capability = AiCapability.TRANSFORM,
          capabilityReadiness = snapshot.transform,
          warmup = EngineWarmupPhase.Warming,
        ),
      onToggleNote = {},
      onSelectAll = {},
      onDeselectAll = {},
      onSelectPreset = {},
      onTransform = {},
      onOpenAiSetup = {},
      onRetryEngine = {},
    )
  }
}

@Composable
private fun AiSetupScreenPreview(state: AiSetupUiState) {
  AiSetupScreen(
    state = state,
    onBack = {},
    onLicenseCheckedChange = {},
    onDownload = {},
    onCancelDownload = {},
    onRetry = {},
    onNotNow = {},
  )
}

private fun notesOnlySnapshot(): AiReadinessSnapshot = deriveAiReadiness(emptyList(), null)

private fun installedWithoutIndexSnapshot(): AiReadinessSnapshot =
  deriveAiReadiness(installedPacks(), null)

private fun installedSnapshot(): AiReadinessSnapshot =
  deriveAiReadiness(installedPacks(), usableManifest())

private fun installedPacks() =
  PinnedModelPacks.PRODUCTION.map { pinned ->
    pinned.toModelPack(state = ModelPackState.INSTALLED, installedAt = NOW)
  }

private fun usableManifest(): IndexManifest =
  IndexManifest(
    embeddingModelId = "embeddinggemma-300m",
    chunkingVersion = 1,
    lexicalScorerVersion = 1,
    hnswIndexVersion = 1,
    lastFullIndexAt = NOW,
    lastIndexedNoteAt = NOW,
  )

private fun state(
  snapshot: AiReadinessSnapshot,
  status: ModelPackDownloadStatus = ModelPackDownloadStatus.Idle,
  sessionActive: Boolean = false,
  licenseAccepted: Boolean = false,
  licenseChecked: Boolean = false,
): AiSetupUiState {
  val packs = buildModelPackRows(PinnedModelPacks.PRODUCTION, snapshot, status, sessionActive)
  return AiSetupUiState(
    readiness = snapshot,
    packs = packs,
    licenseAccepted = licenseAccepted,
    licenseChecked = licenseChecked,
    downloadStatus = status,
    sessionActive = sessionActive,
    transformWarmup = EngineWarmupPhase.Cold,
    askWarmup = EngineWarmupPhase.Cold,
    error = aiSetupError(status, snapshot, packs),
  )
}
