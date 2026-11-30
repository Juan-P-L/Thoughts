package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.EngineWarmupPhase
import com.thoughts.app.domain.setup.deriveAiReadiness
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.feature.ai.AiGateState
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.feature.ai.buildModelPackRows
import com.thoughts.app.feature.askai.AskAiUiState
import com.thoughts.app.feature.askai.AskPhase
import com.thoughts.app.feature.notes.NoteListItem
import com.thoughts.app.feature.transform.TransformSelectionUiState
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.TransformScreen

private const val WIDTH = 400
private const val HEIGHT = 800
private const val NARROW_WIDTH = 320
private const val NARROW_HEIGHT = 640
private const val NOW = 1_700_000_000_000L

/**
 * Screenshot previews render the locale from the `@Preview(locale = …)` configuration, because
 * LayoutLib resolves resources from the preview session and ignores the runtime
 * `createConfigurationContext` override used by `AppLanguageProvider`. The provider itself is
 * exercised by the instrumented tests; these previews verify the localized layouts.
 */
@Composable
private fun LanguageSettingsPreview(language: AppLanguage, darkTheme: Boolean = false, writeFailed: Boolean = false) {
  val readiness =
    deriveAiReadiness(
      PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, NOW) },
      null,
    )
  ThoughtsTheme(darkTheme = darkTheme) {
    SettingsScreen(
      readiness,
      onBack = {},
      language = language,
      onSelectLanguage = {},
      languageWriteFailed = writeFailed,
      listState = rememberLazyListState(initialFirstVisibleItemIndex = 5),
    )
  }
}

@PreviewTest
@Preview(name = "language-english", widthDp = WIDTH, heightDp = HEIGHT)
@Composable
fun LanguageEnglishPreview() = LanguageSettingsPreview(AppLanguage.ENGLISH)

@PreviewTest
@Preview(name = "language-spanish", widthDp = WIDTH, heightDp = HEIGHT, locale = "es")
@Composable
fun LanguageSpanishPreview() = LanguageSettingsPreview(AppLanguage.SPANISH)

@PreviewTest
@Preview(
  name = "language-spanish-dark",
  widthDp = WIDTH,
  heightDp = HEIGHT,
  locale = "es",
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun LanguageSpanishDarkPreview() = LanguageSettingsPreview(AppLanguage.SPANISH, darkTheme = true)

@PreviewTest
@Preview(name = "language-english-narrow", widthDp = NARROW_WIDTH, heightDp = NARROW_HEIGHT, fontScale = 1.3f)
@Composable
fun LanguageEnglishNarrowPreview() = LanguageSettingsPreview(AppLanguage.ENGLISH)

@PreviewTest
@Preview(
  name = "language-spanish-large-text",
  widthDp = NARROW_WIDTH,
  heightDp = NARROW_HEIGHT,
  fontScale = 2f,
  locale = "es",
)
@Composable
fun LanguageSpanishLargeTextPreview() = LanguageSettingsPreview(AppLanguage.SPANISH)

@PreviewTest
@Preview(name = "language-write-error-english", widthDp = NARROW_WIDTH, heightDp = NARROW_HEIGHT, fontScale = 1.3f)
@Composable
fun LanguageWriteErrorEnglishPreview() = LanguageSettingsPreview(AppLanguage.ENGLISH, writeFailed = true)

@PreviewTest
@Preview(name = "language-write-error-spanish", widthDp = NARROW_WIDTH, heightDp = NARROW_HEIGHT, fontScale = 2f, locale = "es")
@Composable
fun LanguageWriteErrorSpanishPreview() = LanguageSettingsPreview(AppLanguage.SPANISH, writeFailed = true)

private fun askSetup(): AiSetupUiState {
  val readiness =
    deriveAiReadiness(
      PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, NOW) },
      IndexManifest(
        embeddingModelId = "embeddinggemma-300m",
        chunkingVersion = 1,
        lexicalScorerVersion = 1,
        hnswIndexVersion = 1,
      ),
    )
  return AiSetupUiState(
    readiness,
    buildModelPackRows(PinnedModelPacks.PRODUCTION, readiness, ModelPackDownloadStatus.Idle, false),
    true,
    false,
    ModelPackDownloadStatus.Idle,
    false,
    EngineWarmupPhase.Warm,
    EngineWarmupPhase.Warm,
    null,
  )
}

@Composable
private fun AskGuidancePreview(answered: Boolean) {
  ThoughtsTheme {
    AskAiScreen(
      askSetup(),
      {},
      {},
      session =
        if (answered) {
          AskAiUiState(
            question = "When is the launch review?",
            answer = "The launch review is on Friday.",
            phase = AskPhase.ANSWERED,
          )
        } else {
          AskAiUiState()
        },
    )
  }
}

@PreviewTest
@Preview(name = "ask-guidance-english", widthDp = WIDTH, heightDp = HEIGHT)
@Composable
fun AskGuidanceEnglishPreview() = AskGuidancePreview(answered = false)

@PreviewTest
@Preview(name = "ask-guidance-spanish-answered", widthDp = WIDTH, heightDp = HEIGHT, locale = "es")
@Composable
fun AskGuidanceSpanishPreview() = AskGuidancePreview(answered = true)

@PreviewTest
@Preview(
  name = "ask-guidance-spanish-large-text",
  widthDp = NARROW_WIDTH,
  heightDp = NARROW_HEIGHT,
  fontScale = 2f,
  locale = "es",
)
@Composable
fun AskGuidanceSpanishLargeTextPreview() = AskGuidancePreview(answered = false)

private val transformNotes =
  listOf(
    NoteListItem(
      note =
        Note(
          id = 1,
          title = "Launch plan",
          bodyMarkdown = "The launch review is on Friday.",
          origin = NoteOrigin.USER,
          createdAt = NOW,
          updatedAt = NOW,
          indexState = IndexState.NOT_INDEXED,
        ),
      tags = emptyList(),
    ),
    NoteListItem(
      note =
        Note(
          id = 2,
          title = "Weekend ideas",
          bodyMarkdown = "Take the train to the coast.",
          origin = NoteOrigin.USER,
          createdAt = NOW,
          updatedAt = NOW,
          indexState = IndexState.NOT_INDEXED,
        ),
      tags = emptyList(),
    ),
  )

@Composable
private fun TransformGuidancePreview() {
  val readiness =
    deriveAiReadiness(
      PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, NOW) },
      IndexManifest(
        embeddingModelId = "embeddinggemma-300m",
        chunkingVersion = 1,
        lexicalScorerVersion = 1,
        hnswIndexVersion = 1,
      ),
    )
  ThoughtsTheme {
    TransformScreen(
      TransformSelectionUiState(notes = transformNotes, isLoading = false),
      AiGateState(AiCapability.TRANSFORM, readiness.transform, EngineWarmupPhase.Warm),
      {}, {}, {}, {}, {}, {},
    )
  }
}

@PreviewTest
@Preview(name = "transform-guidance-english", widthDp = WIDTH, heightDp = HEIGHT)
@Composable
fun TransformGuidanceEnglishPreview() = TransformGuidancePreview()

@PreviewTest
@Preview(name = "transform-guidance-spanish", widthDp = WIDTH, heightDp = HEIGHT, locale = "es")
@Composable
fun TransformGuidanceSpanishPreview() = TransformGuidancePreview()

@PreviewTest
@Preview(
  name = "transform-guidance-spanish-large-text",
  widthDp = NARROW_WIDTH,
  heightDp = NARROW_HEIGHT,
  fontScale = 2f,
  locale = "es",
)
@Composable
fun TransformGuidanceSpanishLargeTextPreview() = TransformGuidancePreview()
