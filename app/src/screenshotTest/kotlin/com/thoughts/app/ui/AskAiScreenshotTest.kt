package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.ai.AskFailure
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.setup.*
import com.thoughts.app.feature.ai.*
import com.thoughts.app.feature.askai.*
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.theme.ThoughtsTheme

@Composable
private fun AskPreview(session: AskAiUiState = AskAiUiState(), dark: Boolean = false) {
  val readiness = deriveAiReadiness(PinnedModelPacks.PRODUCTION.map { it.toModelPack(ModelPackState.INSTALLED, 1) },
    IndexManifest(embeddingModelId = "embeddinggemma-300m", chunkingVersion = 1, lexicalScorerVersion = 1, hnswIndexVersion = 1))
  val state = AiSetupUiState(readiness, buildModelPackRows(PinnedModelPacks.PRODUCTION, readiness, ModelPackDownloadStatus.Idle, false),
    true, false, ModelPackDownloadStatus.Idle, false, EngineWarmupPhase.Warm, EngineWarmupPhase.Warm, null)
  ThoughtsTheme(darkTheme = dark) {
    AskAiScreen(state, {}, {}, session = session)
  }
}

@PreviewTest @Preview(name = "ask-ready", widthDp = 400, heightDp = 800)
@Composable fun AskReadyPreview() = AskPreview()

@PreviewTest @Preview(name = "ask-streaming", widthDp = 400, heightDp = 800)
@Composable fun AskStreamingPreview() = AskPreview(AskAiUiState(question = "When is the project review?", answer = "The review is scheduled for", phase = AskPhase.GENERATING))

@PreviewTest @Preview(name = "ask-answered", widthDp = 400, heightDp = 800)
@Composable fun AskAnsweredPreview() = AskPreview(AskAiUiState(question = "When is the project review?", answer = "The review is on Thursday. Bring the budget draft.", phase = AskPhase.ANSWERED))

@PreviewTest @Preview(name = "ask-stopped", widthDp = 400, heightDp = 800)
@Composable fun AskStoppedPreview() = AskPreview(AskAiUiState(question = "When is the project review?", phase = AskPhase.CANCELLED))

@PreviewTest @Preview(name = "ask-unavailable", widthDp = 400, heightDp = 800)
@Composable fun AskUnavailablePreview() = AskPreview(AskAiUiState(question = "When is the project review?", phase = AskPhase.FAILED, failure = AskFailure.UNAVAILABLE))

@PreviewTest @Preview(name = "ask-dark", widthDp = 400, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable fun AskDarkPreview() = AskPreview(AskAiUiState(question = "When is the project review?", answer = "The review is on Thursday.", phase = AskPhase.ANSWERED), dark = true)

@PreviewTest @Preview(name = "ask-narrow", widthDp = 320, heightDp = 800, fontScale = 1.3f)
@Composable fun AskNarrowPreview() = AskPreview(AskAiUiState(question = "When is the project review?", answer = "The review is scheduled for", phase = AskPhase.GENERATING))

@PreviewTest @Preview(name = "ask-large-text", widthDp = 320, heightDp = 800, fontScale = 2f)
@Composable fun AskLargeTextPreview() = AskPreview(AskAiUiState(question = "When is the project review?", answer = "The review is scheduled for", phase = AskPhase.GENERATING))

private val groundingSources = listOf(com.thoughts.app.domain.ai.AskSource(1, "Launch plan", listOf(2), "The launch review is on Friday and needs two demos."))
private fun groundingState(expanded: Boolean = false, unavailable: Boolean = false) = AskAiUiState(
  question = "When is the launch review?", answer = "The launch review is on Friday.", phase = AskPhase.ANSWERED,
  sources = groundingSources, sourcesExpanded = expanded, sourceUnavailable = unavailable)

@PreviewTest @Preview(name = "ask-sources-collapsed", widthDp = 400, heightDp = 800)
@Composable fun AskSourcesCollapsedPreview() = AskPreview(groundingState())

@PreviewTest @Preview(name = "ask-sources-expanded", widthDp = 400, heightDp = 800)
@Composable fun AskSourcesExpandedPreview() = AskPreview(groundingState(true))

@PreviewTest @Preview(name = "ask-source-unavailable", widthDp = 400, heightDp = 800)
@Composable fun AskSourceUnavailablePreview() = AskPreview(groundingState(true, true))

@PreviewTest @Preview(name = "ask-insufficient", widthDp = 400, heightDp = 800)
@Composable fun AskInsufficientPreview() = AskPreview(AskAiUiState(question = "How many attendees?",
  answer = "The notes do not contain enough information to answer this question.", phase = AskPhase.ANSWERED))

@PreviewTest @Preview(name = "ask-sources-dark", widthDp = 400, heightDp = 800, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable fun AskSourcesDarkPreview() = AskPreview(groundingState(true), dark = true)

@PreviewTest @Preview(name = "ask-sources-narrow", widthDp = 320, heightDp = 800, fontScale = 1.3f)
@Composable fun AskSourcesNarrowPreview() = AskPreview(groundingState(true))

@PreviewTest @Preview(name = "ask-sources-large", widthDp = 320, heightDp = 800, fontScale = 2f)
@Composable fun AskSourcesLargePreview() = AskPreview(groundingState(true))
