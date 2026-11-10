package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.Notes
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.IndexManifest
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
import com.thoughts.app.feature.notes.NotesUiState
import com.thoughts.app.feature.transform.TransformSelectionUiState
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.notes.NotesScreen
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.shell.AppBottomBar
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.TransformScreen

private const val PREVIEW_WIDTH_DP = 400
private const val PREVIEW_HEIGHT_DP = 800

/**
 * Screen-level screenshot tests for the navigation shell. The shell preview assembles the production
 * root Scaffold, bottom bar and Notes screen instead of duplicating their layout.
 */
@PreviewTest
@Preview(
  name = "shell-light",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_NO,
)
@Composable
fun AppShellLightPreview() {
  AppShellPreview(darkTheme = false)
}

@PreviewTest
@Preview(
  name = "shell-dark",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun AppShellDarkPreview() {
  AppShellPreview(darkTheme = true)
}

@Composable
private fun AppShellPreview(darkTheme: Boolean) {
  ThoughtsTheme(darkTheme = darkTheme) {
    Scaffold(
      contentWindowInsets = WindowInsets(0.dp),
      bottomBar = { AppBottomBar(selectedRoute = Notes, onSelect = {}) },
    ) { innerPadding ->
      NotesScreen(
        state = NotesUiState(isLoading = false),
        onOpenSettings = {},
        onCreateNote = {},
        onOpenNote = {},
        onDeleteNote = {},
        onToggleTagFilter = {},
        onClearTagFilters = {},
        onUndoDelete = {},
        onPendingDeleteDismissed = {},
        modifier = Modifier.padding(innerPadding),
      )
    }
  }
}

@PreviewTest
@Preview(
  name = "transform",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun TransformScreenPreview() {
  ThoughtsTheme {
    TransformScreen(
      state = TransformSelectionUiState(isLoading = false),
      gate = readyGate(),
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

@PreviewTest
@Preview(
  name = "ask-ai",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun AskAiScreenPreview() {
  ThoughtsTheme {
    AskAiScreen(state = notesOnlyState(), onOpenSetup = {}, onRetryEngine = {})
  }
}

@PreviewTest
@Preview(
  name = "settings",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SettingsScreenPreview() {
  ThoughtsTheme { SettingsScreen(aiReadiness = notesOnlySnapshot(), onBack = {}) }
}

private fun notesOnlySnapshot(): AiReadinessSnapshot = deriveAiReadiness(emptyList(), null)

private fun installedSnapshot(): AiReadinessSnapshot =
  deriveAiReadiness(
    packs =
      PinnedModelPacks.PRODUCTION.map { pinned ->
        pinned.toModelPack(state = ModelPackState.INSTALLED, installedAt = 1_000)
      },
    indexManifest =
      IndexManifest(
        embeddingModelId = "embeddinggemma-300m",
        chunkingVersion = 1,
        lexicalScorerVersion = 1,
        hnswIndexVersion = 1,
      ),
  )

private fun readyGate(): AiGateState =
  AiGateState(
    capability = AiCapability.TRANSFORM,
    capabilityReadiness = installedSnapshot().transform,
    warmup = EngineWarmupPhase.Warm,
  )

private fun notesOnlyState(): AiSetupUiState {
  val snapshot = notesOnlySnapshot()
  val packs = buildModelPackRows(PinnedModelPacks.PRODUCTION, snapshot, ModelPackDownloadStatus.Idle, false)
  return AiSetupUiState(
    readiness = snapshot,
    packs = packs,
    licenseAccepted = false,
    licenseChecked = false,
    downloadStatus = ModelPackDownloadStatus.Idle,
    sessionActive = false,
    transformWarmup = EngineWarmupPhase.Cold,
    askWarmup = EngineWarmupPhase.Cold,
    error = aiSetupError(ModelPackDownloadStatus.Idle, snapshot, packs),
  )
}
