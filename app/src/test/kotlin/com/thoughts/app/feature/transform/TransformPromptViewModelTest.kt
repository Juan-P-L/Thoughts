package com.thoughts.app.feature.transform

import androidx.lifecycle.ViewModelStore
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.feature.notes.FakeNoteRepository
import com.thoughts.app.feature.notes.MainDispatcherRule
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CompletableDeferred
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
    language: String = "en",
    generatedTitle: String = "Summary of 2 notes",
    noteRepository: NoteRepository = notes,
  ) =
    TransformPromptViewModel(
      sourceNoteIds = sourceNoteIds,
      presetId = presetId,
      generatedTitle = generatedTitle,
      language = language,
      llmModelVersion = "gemma3-1b-it-int4",
      noteRepository = noteRepository,
      aiRepository = ai,
      generatedNoteRepository = generatedNotes,
      generator = generator,
      clock = { now },
      coalesceMillis = 50,
    )

  @Test
  fun newEntriesCaptureBothLanguageDirectionsWithoutChangingSourceContent() = runTest {
    seed(note(1, "Alpha", "Original source"))
    for (language in listOf("en", "es", "en")) {
      val vm = viewModel(sourceNoteIds = listOf(1L), language = language)
      advanceUntilIdle()
      assertEquals(language, generator.requests.last().language)
      assertEquals("Original source", generator.requests.last().sources.single().bodyMarkdown)
      vm.stop()
      advanceUntilIdle()
    }
    assertEquals(3, generator.requests.size)
    assertEquals(3, ai.createdJobs.size)
  }

  @Test
  fun retryAfterStopOrFailureRefreshesLanguageSourcesAndSavedTitleInBothDirections() = runTest {
    seed(note(1, "Alpha", "Original source"))
    for ((initial, next) in listOf("en" to "es", "es" to "en")) {
      for (failed in listOf(false, true)) {
        val before = generator.requests.size
        val jobsBefore = ai.createdJobs.size
        val vm = viewModel(sourceNoteIds = listOf(1L), language = initial, generatedTitle = "Initial title")
        advanceUntilIdle()
        assertEquals(initial, generator.requests.last().language)
        if (failed) generator.send(SummaryEvent.Failed(SummaryFailure.GENERATION_FAILED)) else vm.stop()
        advanceUntilIdle()
        assertTrue(vm.uiState.value.canRetry)
        val refreshedBody = "New source for $next after $failed"
        notes.update(notes.get(1L)!!.copy(bodyMarkdown = refreshedBody))
        vm.retry(language = next, generatedTitle = "Title $next")
        advanceUntilIdle()
        assertEquals(next, generator.requests.last().language)
        assertEquals(refreshedBody, generator.requests.last().sources.single().bodyMarkdown)
        assertEquals(before + 2, generator.requests.size)
        assertEquals(jobsBefore + 2, ai.createdJobs.size)
        generator.send(SummaryEvent.Completed("Same valid result", 1, 2))
        advanceUntilIdle()
        vm.onDraftChange("Edited valid result")
        // A locale-only re-render cannot start a new execution or overwrite the draft's title.
        vm.retry(language = initial, generatedTitle = "Wrong title")
        advanceUntilIdle()
        assertEquals(before + 2, generator.requests.size)
        assertEquals("Edited valid result", vm.uiState.value.draftMarkdown)
        vm.save()
        advanceUntilIdle()
        assertEquals("Title $next", generatedNotes.drafts.last().title)
        assertEquals("Edited valid result", generatedNotes.drafts.last().bodyMarkdown)
        assertEquals(refreshedBody, generatedNotes.drafts.last().sources.single().excerpt)
        // The channel fake stays open after terminal events: dispose the prior entry before
        // sending the next scenario's events through the same test-controlled channel.
        ViewModelStore().apply { put("iteration", vm); clear() }
      }
    }
  }

  @Test
  fun initialLanguageIsCapturedBeforeSuspendingSourceLoadAndDraftKeepsItsTitle() = runTest {
    seed(note(1, "Alpha", "Original source"))
    val gate = CompletableDeferred<Unit>()
    val loadingNotes = object : NoteRepository by notes {
      override suspend fun get(id: Long): Note? { gate.await(); return notes.get(id) }
    }
    var uiLanguage = "en"
    val vm = viewModel(sourceNoteIds = listOf(1L), language = uiLanguage,
      generatedTitle = "English title", noteRepository = loadingNotes)
    runCurrent()
    assertTrue(generator.requests.isEmpty())
    uiLanguage = "es"
    // Retry is not a locale update API and must ignore actions while loading/running.
    vm.retry(uiLanguage, "Spanish title")
    gate.complete(Unit)
    advanceUntilIdle()
    assertEquals("en", generator.requests.single().language)
    generator.send(SummaryEvent.Delta("Original draft"))
    advanceUntilIdle()
    assertEquals("Original draft", vm.uiState.value.draftMarkdown)
    vm.retry(uiLanguage, "Spanish title")
    advanceUntilIdle()
    assertEquals(1, generator.requests.size)
    generator.send(SummaryEvent.Completed("Original draft", 1, 2))
    advanceUntilIdle()
    vm.onDraftChange("Edited original")
    vm.save()
    advanceUntilIdle()
    assertEquals("English title", generatedNotes.drafts.single().title)
    assertEquals("Edited original", generatedNotes.drafts.single().bodyMarkdown)
  }

  @Test
  fun retryLanguageIsCapturedBeforeSuspendingReloadRatherThanReadAtGenerationTime() = runTest {
    seed(note(1, "Alpha", "Original source"))
    var gate: CompletableDeferred<Unit>? = null
    val loadingNotes = object : NoteRepository by notes {
      override suspend fun get(id: Long): Note? { gate?.await(); return notes.get(id) }
    }
    val vm = viewModel(sourceNoteIds = listOf(1L), noteRepository = loadingNotes)
    advanceUntilIdle()
    vm.stop()
    advanceUntilIdle()
    val reload = CompletableDeferred<Unit>()
    gate = reload
    vm.retry("es", "Spanish title")
    runCurrent()
    assertEquals(1, generator.requests.size)
    vm.retry("en", "Later locale title")
    reload.complete(Unit)
    advanceUntilIdle()
    assertEquals(listOf("en", "es"), generator.requests.map { it.language })
    generator.send(SummaryEvent.Completed("Same valid result", 1, 2))
    advanceUntilIdle()
    vm.save()
    advanceUntilIdle()
    assertEquals("Spanish title", generatedNotes.drafts.single().title)
  }
  @Test
  fun retryAfterUiLanguageChangeUsesCurrentLanguageRatherThanRetainedConstructor() = runTest {
    seed(note(1, "Alpha", "Alpha body"))
    val viewModel = viewModel(sourceNoteIds = listOf(1L))
    advanceUntilIdle()
    assertEquals("en", generator.requests.single().language)
    viewModel.stop()
    advanceUntilIdle()

    // Retry receives the current action inputs even though this entry ViewModel is retained.
    // Expected new execution language is Spanish; identical valid body text is acceptable.
    viewModel.retry(language = "es", generatedTitle = "Resumen de 1 nota")
    advanceUntilIdle()
    assertEquals(2, generator.requests.size)
    assertEquals("es", generator.requests.last().language)
  }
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
    assertEquals("summary-v2", job.promptTemplateVersion)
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
}
