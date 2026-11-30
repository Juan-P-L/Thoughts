package com.thoughts.app.ui

import com.android.tools.screenshot.PreviewTest
import android.content.res.Configuration
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.index.LibraryReindexState
import com.thoughts.app.domain.index.ReindexFailure
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.setup.deriveAiReadiness
import com.thoughts.app.feature.ai.buildModelPackRows
import com.thoughts.app.feature.settings.IndexCounts
import com.thoughts.app.feature.settings.IndexSettingsState
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.theme.ThoughtsTheme

@PreviewTest
@Preview(name = "index-populated-light", widthDp = 400, heightDp = 800)
@Composable fun SettingsPopulatedPreview() = SettingsIndexPreview()

@PreviewTest
@Preview(name = "index-running-dark", widthDp = 400, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable fun SettingsRunningPreview() = SettingsIndexPreview(true, LibraryReindexState(ReindexPhase.RUNNING, 60, 17, 15, 1, 1))

@PreviewTest
@Preview(name = "index-failed-narrow-large", widthDp = 320, heightDp = 800, fontScale = 1.3f)
@Composable fun SettingsFailedPreview() = SettingsIndexPreview(run = LibraryReindexState(ReindexPhase.FAILED, 60, 17, 15, 1, 1, ReindexFailure.OPERATION_FAILED))

@PreviewTest
@Preview(name = "index-empty-narrow-2x", widthDp = 320, heightDp = 800, fontScale = 2f)
@Composable fun SettingsEmptyPreview() = SettingsIndexPreview(run = LibraryReindexState(ReindexPhase.NO_WORK), empty = true)

@PreviewTest
@Preview(name = "models-installed", widthDp = 400, heightDp = 800)
@Composable fun SettingsModelsPreview() = SettingsIndexPreview(section = 2)

@Composable
private fun SettingsIndexPreview(dark: Boolean = false, run: LibraryReindexState = LibraryReindexState(), empty: Boolean = false, section: Int = 3) {
  val readiness = deriveAiReadiness(PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, 1000) }, null)
  ThoughtsTheme(darkTheme = dark) {
    SettingsScreen(readiness, onBack = {},
      modelPacks = buildModelPackRows(PinnedModelPacks.PRODUCTION, readiness, ModelPackDownloadStatus.Idle, false),
      indexState = IndexSettingsState(loading = false, counts = if (empty) IndexCounts() else IndexCounts(60, 20, 10, 25, 5),
        lastFullIndexAt = if (empty) null else 1794870000000, lastIndexedNoteAt = if (empty) null else 1794880000000, run = run),
      listState = rememberLazyListState(initialFirstVisibleItemIndex = section))
  }
}
