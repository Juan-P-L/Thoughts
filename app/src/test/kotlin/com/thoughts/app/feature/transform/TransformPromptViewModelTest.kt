package com.thoughts.app.feature.transform

import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.feature.notes.FakeNoteRepository
import com.thoughts.app.feature.notes.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransformPromptViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val notes = FakeNoteRepository()
  private val ai = FakeAiRepository()
  private val generatedNotes = FakeGeneratedNoteRepository()
  private val generator = FakeSelectionSummaryGenerator()
  private var now = 5_000L

  private fun note(id: Long, title: String, body: String): Note =
    Note(
      id = id,
      title = title,
      bodyMarkdown = body,
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = 1_000,
      indexState = IndexState.NOT_INDEXED,
    )

  private suspend fun seed(vararg items: Note) {
    items.forEach { notes.create(it) }
  }

  private fun viewModel(
    sourceNoteIds: List<Long> = listOf(1L, 2L),
    presetId: String = "summarize",
  ) =
    TransformPromptViewModel(
      sourceNoteIds = sourceNoteIds,
      presetId = presetId,
      generatedTitle = "Summary of 2 notes",
      language = "en",
      llmModelVersion = "gemma3-1b-it-int4",
      noteRepository = notes,
      aiRepository = ai,
      generatedNoteRepository = generatedNotes,
      generator = generator,
      clock = { now },
      coalesceMillis = 50,
    )

  @Test
  fun streamsCoalescedDeltasIntoOnePreviewThenCompletes() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()

    val preparing = viewModel.uiState.value
    assertEquals(TransformPromptPhase.PREPARING, preparing.phase)
    assertEquals(2, preparing.sourceCount)

    generator.send(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
    generator.send(SummaryEvent.Delta("Hello"))
    runCurrent()
    assertEquals(TransformPromptPhase.WRITING_FINAL, viewModel.uiState.value.phase)
    // The first delta is buffered; no recomposition until the 50 ms window elapses.
    assertEquals("", viewModel.uiState.value.draftMarkdown)

    generator.send(SummaryEvent.Delta(" world"))
    runCurrent()
    advanceTimeBy(50)
    runCurrent()
    assertEquals("Hello world", viewModel.uiState.value.draftMarkdown)
    assertTrue(viewModel.uiState.value.isStreaming)

    generator.send(SummaryEvent.Completed("Hello world", firstTokenMillis = 120, elapsedMillis = 300))
    advanceUntilIdle()

    val completed = viewModel.uiState.value
    assertEquals(TransformPromptPhase.COMPLETED, completed.phase)
    assertTrue(viewModel.uiState.value.isEditable)
    assertTrue(viewModel.uiState.value.canSave)
    assertEquals("Hello world", completed.draftMarkdown)
    assertEquals(AiJobState.COMPLETED, ai.updatedJobs.last().state)
  }

  @Test
  fun firstDeltaMarksTheJobStreaming() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()
    assertEquals(AiJobState.GENERATING, ai.createdJobs.single().state)

    generator.send(SummaryEvent.Delta("x"))
    runCurrent()

    assertEquals(AiJobState.STREAMING, ai.updatedJobs.last().state)
  }

  @Test
  fun stopClearsThePartialPreviewAndMarksTheJobCancelled() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()

    generator.send(SummaryEvent.Delta("partial"))
    runCurrent()
    advanceTimeBy(50)
    runCurrent()
    assertEquals("partial", viewModel.uiState.value.draftMarkdown)

    viewModel.stop()
    advanceUntilIdle()

    val cancelled = viewModel.uiState.value
    assertEquals(TransformPromptPhase.CANCELLED, cancelled.phase)
    assertEquals("", cancelled.draftMarkdown)
    assertTrue(cancelled.canRetry)
    assertEquals(AiJobState.CANCELLED, ai.updatedJobs.last().state)
    assertTrue(generatedNotes.drafts.isEmpty())
  }

  @Test
  fun savePersistsEditedMarkdownWithRankOrderedProvenance() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()
    generator.send(SummaryEvent.Completed("Draft", 100, 200))
    advanceUntilIdle()

    viewModel.onDraftChange("Edited summary")
    assertTrue(viewModel.uiState.value.canSave)
    viewModel.save()
    advanceUntilIdle()

    val saved = viewModel.uiState.value
    assertEquals(TransformPromptPhase.SAVED, saved.phase)
    assertNotNull(saved.savedNoteId)

    val draft = generatedNotes.drafts.single()
    assertEquals("Edited summary", draft.bodyMarkdown)
    assertEquals("Summary of 2 notes", draft.title)
    assertEquals(now, draft.createdAt)
    assertEquals(2, draft.sources.size)
    assertEquals(listOf(1L, 2L), draft.sources.map { it.noteId })
    assertEquals(listOf("Alpha", "Beta"), draft.sources.map { it.noteTitle })
    assertEquals(listOf("Alpha body", "Beta body"), draft.sources.map { it.excerpt })
    assertEquals(ai.createdJobs.single().id, draft.jobId)
  }

  @Test
  fun discardWritesNothingAndKeepsTheLibraryUnchanged() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()
    generator.send(SummaryEvent.Completed("Draft", 100, 200))
    advanceUntilIdle()

    viewModel.onDraftChange("Edited")
    viewModel.discard()
    advanceUntilIdle()

    assertTrue(generatedNotes.drafts.isEmpty())
    assertEquals(TransformPromptPhase.COMPLETED, viewModel.uiState.value.phase)
  }

  @Test
  fun missingSourcesShowTheMissingStateAndStartNoJob() = runTest {
    val viewModel = viewModel(sourceNoteIds = listOf(99L))
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(TransformPromptPhase.EMPTY_SOURCES, state.phase)
    assertEquals(EmptySourcesReason.MISSING, state.emptyReason)
    assertTrue(ai.createdJobs.isEmpty())
    assertTrue(ai.failIncompleteCalls.isEmpty())
    assertTrue(generator.requests.isEmpty())
  }

  @Test
  fun blankSourcesShowTheNoContentState() = runTest {
    seed(note(1, "Alpha", "   "))
    val viewModel = viewModel(sourceNoteIds = listOf(1L))
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(TransformPromptPhase.EMPTY_SOURCES, state.phase)
    assertEquals(EmptySourcesReason.NO_CONTENT, state.emptyReason)
    assertTrue(ai.createdJobs.isEmpty())
  }

  @Test
  fun droppedSourcesAreExcludedFromTheSnapshotButRetainedOnesSummarize() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "   "))
    val viewModel = viewModel(sourceNoteIds = listOf(1L, 2L, 77L))
    advanceUntilIdle()

    assertEquals(1, viewModel.uiState.value.sourceCount)
    assertEquals(listOf(1L), generator.requests.single().sources.map { it.noteId })
    assertEquals(listOf(1L), ai.createdJobs.single().sourceNoteIds)
  }

  @Test
  fun nonSummarizePresetIsUnsupportedAndStartsNoWork() = runTest {
    val viewModel = viewModel(presetId = "key_insights")
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(TransformPromptPhase.UNSUPPORTED_PRESET, state.phase)
    assertEquals(TransformPreset.KEY_INSIGHTS, state.preset)
    assertEquals(2, state.sourceCount)
    assertTrue(ai.createdJobs.isEmpty())
    assertTrue(generator.requests.isEmpty())
    assertFalse(state.canRetry)
  }

  @Test
  fun unknownPresetFallsBackToSummarize() = runTest {
    seed(note(1, "Alpha", "Alpha body"))
    val viewModel = viewModel(sourceNoteIds = listOf(1L), presetId = "stale-preset")
    advanceUntilIdle()

    assertEquals(TransformPreset.SUMMARIZE, viewModel.uiState.value.preset)
    assertEquals(1, ai.createdJobs.size)
  }

  @Test
  fun initFinalizesInterruptedJobsBeforeCreatingTheNewOne() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    viewModel()
    advanceUntilIdle()

    val (atMillis, error) = ai.failIncompleteCalls.single()
    assertEquals(now, atMillis)
    assertEquals("interrupted", error)

    val job = ai.createdJobs.single()
    assertEquals(listOf(1L, 2L), job.sourceNoteIds)
    assertEquals("summarize", job.presetId)
    assertEquals("summary-v3", job.promptTemplateVersion)
    assertEquals("gemma3-1b-it-int4", job.llmModelVersion)
    assertEquals(AiJobState.GENERATING, job.state)
  }

  @Test
  fun engineFailureMarksTheJobFailedAndShowsTheEngineError() = runTest {
    seed(note(1, "Alpha", "Alpha body"))
    val viewModel = viewModel(sourceNoteIds = listOf(1L))
    advanceUntilIdle()

    generator.send(SummaryEvent.Failed(SummaryFailure.MODEL_UNAVAILABLE))
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertEquals(TransformPromptPhase.FAILED, state.phase)
    assertEquals(SummaryFailure.MODEL_UNAVAILABLE, state.failure)
    assertTrue(state.showOpenSetup)
    assertEquals(AiJobState.FAILED, ai.updatedJobs.last().state)
    assertEquals("MODEL_UNAVAILABLE", ai.updatedJobs.last().error)
    assertTrue(generatedNotes.drafts.isEmpty())
  }

  @Test
  fun draftEditsAreIgnoredWhileStreaming() = runTest {
    seed(note(1, "Alpha", "Alpha body"))
    val viewModel = viewModel(sourceNoteIds = listOf(1L))
    advanceUntilIdle()
    generator.send(SummaryEvent.Delta("streamed"))
    runCurrent()

    viewModel.onDraftChange("tampered")

    assertEquals("", viewModel.uiState.value.draftMarkdown)
    assertNull(viewModel.uiState.value.savedNoteId)
  }

  @Test
  fun laterSourceFailureClearsEarlierSectionAndCannotSavePartialResult() = runTest {
    seed(note(1, "Alpha", "Alpha body"), note(2, "Beta", "Beta body"))
    val viewModel = viewModel()
    advanceUntilIdle()
    generator.send(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
    generator.send(SummaryEvent.Delta("## 1. Alpha\n\n- Supported fact"))
    runCurrent()
    advanceTimeBy(50)
    runCurrent()
    assertTrue(viewModel.uiState.value.draftMarkdown.isNotBlank())

    generator.send(SummaryEvent.Failed(SummaryFailure.GENERATION_FAILED))
    advanceUntilIdle()
    assertEquals(TransformPromptPhase.FAILED, viewModel.uiState.value.phase)
    assertEquals("", viewModel.uiState.value.draftMarkdown)
    assertFalse(viewModel.uiState.value.canSave)
    assertEquals(AiJobState.FAILED, ai.updatedJobs.last().state)
    viewModel.save()
    advanceUntilIdle()
    assertTrue(generatedNotes.drafts.isEmpty())
  }
  @Test
  fun retrySnapshotsCurrentLanguageAndDoesNotRewriteExistingDraftOrRunningRequest() = runTest {
    seed(note(1, "Alpha", "Alpha body"))
    val vm=viewModel(sourceNoteIds=listOf(1L))
    advanceUntilIdle()
    assertEquals("en",generator.requests.single().language)
    // Locale change alone has no mutation path into the active request/draft.
    vm.retry("es")
    advanceUntilIdle()
    assertEquals("en",generator.requests.single().language)
    vm.stop()
    advanceUntilIdle()
    vm.retry("es")
    advanceUntilIdle()
    assertEquals(listOf("en","es"),generator.requests.map { it.language })
    vm.retry("en") // In-flight retry is ignored; selected language cannot mutate it.
    advanceUntilIdle()
    assertEquals(listOf("en","es"),generator.requests.map { it.language })
    vm.stop()
    advanceUntilIdle()
    vm.retry("en")
    advanceUntilIdle()
    assertEquals(listOf("en","es","en"),generator.requests.map { it.language })
  }
}
