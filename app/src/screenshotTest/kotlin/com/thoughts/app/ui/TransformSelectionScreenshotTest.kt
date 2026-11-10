package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.EngineWarmupPhase
import com.thoughts.app.domain.setup.deriveAiReadiness
import com.thoughts.app.feature.ai.AiGateState
import com.thoughts.app.feature.notes.NoteListItem
import com.thoughts.app.feature.transform.EmptySourcesReason
import com.thoughts.app.feature.transform.TransformPreset
import com.thoughts.app.feature.transform.TransformPromptPhase
import com.thoughts.app.feature.transform.TransformPromptUiState
import com.thoughts.app.feature.transform.TransformSelectionUiState
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.TransformPromptScreen
import com.thoughts.app.ui.transform.TransformScreen

private const val PREVIEW_WIDTH_DP = 400
private const val PREVIEW_HEIGHT_DP = 800
private const val NARROW_WIDTH_DP = 320
private const val NARROW_HEIGHT_DP = 640
private const val NOW = 1_700_000_000_000L

private val workTag = Tag(id = 1, name = "Work", createdAt = NOW)
private val urgentTag = Tag(id = 2, name = "Urgent", createdAt = NOW)
private val personalTag = Tag(id = 3, name = "Personal", createdAt = NOW)
private val ideasTag = Tag(id = 4, name = "Ideas", createdAt = NOW)

private val groceries =
  NoteListItem(
    note = note(id = 1, title = "Groceries", body = "- Milk\n- Eggs\n- Coffee beans", minutesAgo = 2),
    tags = listOf(workTag),
  )
private val weekend =
  NoteListItem(
    note =
      note(
        id = 2,
        title = "Weekend ideas",
        body = "Book a train to the coast, pack light, and take the camera.",
        minutesAgo = 95,
      ),
    tags = listOf(workTag, urgentTag, ideasTag),
  )
private val meeting =
  NoteListItem(
    note =
      note(
        id = 3,
        title = "Planning meeting",
        body = "Agree on the next milestone and the people who own each action.",
        minutesAgo = 60 * 24,
      ),
    tags = listOf(personalTag),
  )

private val fixtureItems = listOf(groceries, weekend, meeting)

@PreviewTest
@Preview(
  name = "transform-selection-light",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_NO,
)
@Composable
fun TransformSelectionLightPreview() {
  TransformPreview(darkTheme = false, state = transformState())
}

@PreviewTest
@Preview(
  name = "transform-selection-dark",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun TransformSelectionDarkPreview() {
  TransformPreview(darkTheme = true, state = transformState())
}

@PreviewTest
@Preview(
  name = "transform-selection-key-insights",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun TransformSelectionKeyInsightsPreview() {
  TransformPreview(
    darkTheme = false,
    state =
      transformState(
        selectedNoteIds = setOf(groceries.note.id, meeting.note.id),
        preset = TransformPreset.KEY_INSIGHTS,
      ),
  )
}

@PreviewTest
@Preview(
  name = "transform-selection-empty",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun TransformSelectionEmptyPreview() {
  TransformPreview(darkTheme = false, state = transformState(notes = emptyList()))
}

@PreviewTest
@Preview(
  name = "transform-selection-320dp-1-3x",
  showBackground = true,
  widthDp = NARROW_WIDTH_DP,
  heightDp = NARROW_HEIGHT_DP,
  fontScale = 1.3f,
)
@Composable
fun TransformSelectionNarrowLargeFontPreview() {
  TransformPreview(
    darkTheme = false,
    state =
      transformState(
        selectedNoteIds = setOf(groceries.note.id, weekend.note.id),
        preset = TransformPreset.TIMELINE,
      ),
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-streaming",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SummaryPromptStreamingPreview() {
  SummaryPromptPreview(
    state =
      promptState(
        phase = TransformPromptPhase.WRITING_FINAL,
        draft = "## Weekend plan\n\n- Book a train to the coast",
      ),
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-completed",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SummaryPromptCompletedPreview() {
  SummaryPromptPreview(state = promptState(phase = TransformPromptPhase.COMPLETED, draft = SUMMARY_TEXT))
}

@PreviewTest
@Preview(
  name = "summary-prompt-saved",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SummaryPromptSavedPreview() {
  SummaryPromptPreview(
    state =
      promptState(
        phase = TransformPromptPhase.SAVED,
        draft = SUMMARY_TEXT,
        savedNoteId = 42,
      ),
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-engine-error",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SummaryPromptEngineErrorPreview() {
  SummaryPromptPreview(
    state =
      promptState(
        phase = TransformPromptPhase.FAILED,
        failure = SummaryFailure.MODEL_UNAVAILABLE,
      ),
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-unsupported-preset",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun SummaryPromptUnsupportedPreview() {
  SummaryPromptPreview(
    state =
      promptState(
        phase = TransformPromptPhase.UNSUPPORTED_PRESET,
        preset = TransformPreset.KEY_INSIGHTS,
      ),
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-dark",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun SummaryPromptDarkPreview() {
  SummaryPromptPreview(
    state = promptState(phase = TransformPromptPhase.COMPLETED, draft = SUMMARY_TEXT),
    darkTheme = true,
  )
}

@PreviewTest
@Preview(
  name = "summary-prompt-320dp-1-3x",
  showBackground = true,
  widthDp = NARROW_WIDTH_DP,
  heightDp = NARROW_HEIGHT_DP,
  fontScale = 1.3f,
)
@Composable
fun SummaryPromptNarrowLargeFontPreview() {
  SummaryPromptPreview(
    state = promptState(phase = TransformPromptPhase.COMPLETED, draft = SUMMARY_TEXT),
  )
}

@Composable
private fun SummaryPromptPreview(darkTheme: Boolean = false, state: TransformPromptUiState) {
  ThoughtsTheme(darkTheme = darkTheme) {
    TransformPromptScreen(
      state = state,
      onDraftChange = {},
      onStop = {},
      onSave = {},
      onRetry = {},
      onDone = {},
      onOpenSetup = {},
      onOpenNote = {},
      onBack = {},
    )
  }
}

private fun promptState(
  phase: TransformPromptPhase,
  draft: String = "",
  preset: TransformPreset = TransformPreset.SUMMARIZE,
  failure: SummaryFailure? = null,
  emptyReason: EmptySourcesReason? = null,
  completedParts: Int = 0,
  totalParts: Int = 0,
  savedNoteId: Long? = null,
): TransformPromptUiState =
  TransformPromptUiState(
    phase = phase,
    sourceCount = 2,
    preset = preset,
    draftMarkdown = draft,
    completedParts = completedParts,
    totalParts = totalParts,
    failure = failure,
    emptyReason = emptyReason,
    savedNoteId = savedNoteId,
  )

private const val SUMMARY_TEXT =
  "## Weekly summary\n\n- Two notes mention the market trip\n- Finish the draft by Friday"

@Composable
private fun TransformPreview(darkTheme: Boolean, state: TransformSelectionUiState) {
  ThoughtsTheme(darkTheme = darkTheme) {
    TransformScreen(
      state = state,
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

private fun readyGate(): AiGateState {
  val snapshot =
    deriveAiReadiness(
      packs =
        PinnedModelPacks.PRODUCTION.map { pinned ->
          pinned.toModelPack(state = ModelPackState.INSTALLED, installedAt = NOW)
        },
      indexManifest =
        IndexManifest(
          embeddingModelId = "embeddinggemma-300m",
          chunkingVersion = 1,
          lexicalScorerVersion = 1,
          hnswIndexVersion = 1,
        ),
    )
  return AiGateState(
    capability = AiCapability.TRANSFORM,
    capabilityReadiness = snapshot.transform,
    warmup = EngineWarmupPhase.Warm,
  )
}

private fun transformState(
  selectedNoteIds: Set<Long> = emptySet(),
  preset: TransformPreset = TransformPreset.DEFAULT,
  notes: List<NoteListItem> = fixtureItems,
): TransformSelectionUiState =
  TransformSelectionUiState(
    notes = notes,
    selectedNoteIds = selectedNoteIds,
    preset = preset,
    isLoading = false,
  )

private fun note(id: Long, title: String, body: String, minutesAgo: Int): Note =
  Note(
    id = id,
    title = title,
    bodyMarkdown = body,
    origin = NoteOrigin.USER,
    createdAt = NOW - minutesAgo * 60_000L,
    updatedAt = NOW - minutesAgo * 60_000L,
    indexState = IndexState.NOT_INDEXED,
  )
