package com.thoughts.app.feature.askai

import com.thoughts.app.domain.ai.*
import com.thoughts.app.feature.notes.MainDispatcherRule
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)
class AskAiViewModelTest {
  @get:Rule val dispatcher = MainDispatcherRule()
  private val requests = mutableListOf<AskRequest>()
  private val events = Channel<AskEvent>(Channel.UNLIMITED)
  private var cancellations = 0
  private fun model() = AskAiViewModel { request ->
    requests += request
    flow { try { for (event in events) emit(event) } finally { cancellations++ } }
  }
  private fun AskAiViewModel.ask(text: String = "Question", language: String = "en") {
    editQuestion(text); submit(language, true)
  }

  @Test fun blankAndBlockedStartNothing() = runTest {
    val vm = model(); vm.ask("  "); vm.editQuestion("Question"); vm.submit("es", false); runCurrent()
    assertTrue(requests.isEmpty()); assertEquals(AskPhase.IDLE, vm.uiState.value.phase)
  }
  @Test fun stagesCoalesceAndCompletionFlushesImmediately() = runTest {
    val vm = model(); vm.ask(); runCurrent()
    events.send(AskEvent.Stage(AskStage.GENERATING)); events.send(AskEvent.Delta("Part")); runCurrent()
    assertEquals("", vm.uiState.value.answer)
    advanceTimeBy(51); runCurrent(); assertEquals("Part", vm.uiState.value.answer)
    events.send(AskEvent.Completed("Final")); runCurrent()
    assertEquals("Final", vm.uiState.value.answer); assertEquals(AskPhase.ANSWERED, vm.uiState.value.phase)
    vm.clearSession(); runCurrent()
  }
  @Test fun singleFlightIgnoresSubmitWhileRunning() = runTest {
    val vm = model(); vm.ask(); runCurrent(); vm.ask("Ignored", "es"); runCurrent()
    assertEquals(listOf(AskRequest("Question", "en")), requests)
    vm.clearSession(); runCurrent()
  }
  @Test fun stopCancelsAndDiscardsEntirePartialKeepingQuestion() = runTest {
    val vm = model(); vm.ask(); runCurrent(); events.send(AskEvent.Delta("Partial")); advanceTimeBy(60); runCurrent()
    vm.stop(); runCurrent(); assertEquals(1, cancellations)
    assertEquals("", vm.uiState.value.answer); assertEquals("Question", vm.uiState.value.question)
    assertEquals(AskPhase.CANCELLED, vm.uiState.value.phase)
  }
  @Test fun clearActiveAndTerminalStatesResetsAllContent() = runTest {
    val vm = model(); vm.ask(); runCurrent(); vm.clearSession(); runCurrent()
    assertEquals(AskAiUiState(), vm.uiState.value)
    vm.ask(); runCurrent(); events.send(AskEvent.Completed("Done")); runCurrent()
    vm.editQuestion("Draft"); vm.clearSession(); runCurrent(); assertEquals(AskAiUiState(), vm.uiState.value)
  }
  @Test fun languageIsCapturedPerExecutionInBothDirectionsWithoutHistory() = runTest {
    val vm = model()
    for (language in listOf("en", "es", "en")) {
      vm.ask("  $language question  ", language); runCurrent()
      assertEquals(language, vm.uiState.value.language)
      events.send(AskEvent.Completed("Answer $language")); runCurrent()
    }
    assertEquals(listOf("en", "es", "en"), requests.map { it.language })
    assertEquals(listOf("en question", "es question", "en question"), requests.map { it.question })
    assertEquals("Answer en", vm.uiState.value.answer); vm.clearSession(); runCurrent()
  }
  @Test fun newQuestionReplacesPriorExchangeAndLateTerminalEventsAreIgnored() = runTest {
    val vm = model(); vm.ask("First"); runCurrent(); events.send(AskEvent.Completed("First answer")); runCurrent()
    events.send(AskEvent.Delta("late")); runCurrent(); assertEquals("First answer", vm.uiState.value.answer)
    vm.ask("Second", "es"); runCurrent(); assertEquals("Second", vm.uiState.value.question)
    assertEquals("", vm.uiState.value.answer); vm.clearSession(); runCurrent()
  }
  @Test fun failureAndExceptionDiscardPartialAndAllowNewQuestion() = runTest {
    val vm = AskAiViewModel { flow { emit(AskEvent.Delta("Partial")); throw IllegalStateException("private") } }
    vm.ask(); advanceUntilIdle(); assertEquals(AskPhase.FAILED, vm.uiState.value.phase)
    assertEquals(AskFailure.GENERATION, vm.uiState.value.failure); assertEquals("", vm.uiState.value.answer)
    vm.ask("Another"); advanceUntilIdle(); assertEquals("Another", vm.uiState.value.question)
  }
  @Test fun unexpectedlyEndedAndBlankCompletedStreamsFail() = runTest {
    for (generator in listOf(AskAnswerGenerator { emptyFlow() }, AskAnswerGenerator { flowOf(AskEvent.Completed(" ")) })) {
      val vm = AskAiViewModel(generator); vm.ask(); advanceUntilIdle(); assertEquals(AskPhase.FAILED, vm.uiState.value.phase)
    }
  }
  @Test fun unavailableDefaultIsHonestAndNotBusy() = runTest {
    val vm = AskAiViewModel(UnavailableAskAnswerGenerator); vm.ask(); advanceUntilIdle()
    assertEquals(AskFailure.UNAVAILABLE, vm.uiState.value.failure); assertFalse(vm.uiState.value.isRunning)
    assertEquals("", vm.uiState.value.answer)
  }
  @Test fun staleProducerAfterStopCannotRestoreOrOverwriteNewExchange() = runTest {
    var staleEmissions = 0
    val vm = AskAiViewModel { request -> object : Flow<AskEvent> {
      override suspend fun collect(collector: FlowCollector<AskEvent>) {
        try { collector.emit(AskEvent.Delta("partial")); awaitCancellation() }
        finally { withContext(NonCancellable) {
          delay(100); staleEmissions++
          collector.emit(AskEvent.Completed("stale ${request.question}"))
        } }
      }
    } }
    vm.ask("Old"); runCurrent(); vm.stop(); vm.ask("New", "es"); runCurrent()
    advanceTimeBy(110); runCurrent(); assertEquals("New", vm.uiState.value.question)
    assertEquals(1, staleEmissions); assertNotEquals("stale Old", vm.uiState.value.answer); vm.clearSession(); advanceUntilIdle()
    assertEquals(AskAiUiState(), vm.uiState.value)
  }
  @Test fun completionPublishesSourcesCollapsedAndReplacementClearsMetadata() = runTest {
    val vm = model(); vm.ask(); runCurrent()
    val source = AskSource(7, "Launch", listOf(4), "Friday")
    events.send(AskEvent.Completed("Friday", listOf(source))); runCurrent()
    assertEquals(listOf(source), vm.uiState.value.sources); assertFalse(vm.uiState.value.sourcesExpanded)
    vm.toggleSources(); assertTrue(vm.uiState.value.sourcesExpanded)
    vm.ask("New"); runCurrent(); assertTrue(vm.uiState.value.sources.isEmpty()); assertFalse(vm.uiState.value.sourcesExpanded)
    vm.stop(); assertTrue(vm.uiState.value.sources.isEmpty()); vm.clearSession(); runCurrent()
  }

  @Test fun sourceOpeningChecksCurrentExistenceAndRejectsUnmappedIds() = runTest {
    val notes = com.thoughts.app.feature.notes.FakeNoteRepository()
    val note = notes.create(com.thoughts.app.domain.model.Note(title = "Launch", bodyMarkdown = "Friday",
      origin = com.thoughts.app.domain.model.NoteOrigin.USER, createdAt = 1, updatedAt = 1,
      indexState = com.thoughts.app.domain.model.IndexState.INDEXED))
    val vm = AskAiViewModel(AskAnswerGenerator { flowOf(AskEvent.Completed("Friday", listOf(AskSource(note.id, "Launch", listOf(1), "Friday")))) }, notes)
    val opened = mutableListOf<Long>()
    vm.ask(); advanceUntilIdle(); vm.openSource(999, opened::add); advanceUntilIdle(); assertTrue(opened.isEmpty())
    vm.openSource(note.id, opened::add); advanceUntilIdle(); assertEquals(listOf(note.id), opened)
    notes.softDelete(note.id, 2); vm.openSource(note.id, opened::add); advanceUntilIdle()
    assertEquals(1, opened.size); assertTrue(vm.uiState.value.sourceUnavailable)
    vm.clearSession(); assertFalse(vm.uiState.value.sourceUnavailable)
  }

  @Test fun noncooperativeLateSourceCheckCannotNavigateAfterClear() = runTest {
    val delegate = com.thoughts.app.feature.notes.FakeNoteRepository()
    val note = delegate.create(com.thoughts.app.domain.model.Note(title = "Launch", bodyMarkdown = "Friday",
      origin = com.thoughts.app.domain.model.NoteOrigin.USER, createdAt = 1, updatedAt = 1,
      indexState = com.thoughts.app.domain.model.IndexState.INDEXED))
    val slow = object : com.thoughts.app.domain.repository.NoteRepository by delegate {
      override suspend fun get(id: Long) = withContext(NonCancellable) { delay(100); note }
    }
    val vm = AskAiViewModel(AskAnswerGenerator { flowOf(AskEvent.Completed("Friday", listOf(AskSource(note.id, "Launch", listOf(1), "Friday")))) }, slow)
    val opened = mutableListOf<Long>(); vm.ask(); advanceUntilIdle(); vm.openSource(note.id, opened::add); runCurrent()
    vm.clearSession(); advanceUntilIdle(); assertTrue(opened.isEmpty()); assertEquals(AskAiUiState(), vm.uiState.value)
  }

  @Test fun newerSourceSelectionInvalidatesAnEarlierNoncooperativeLookup() = runTest {
    val delegate = com.thoughts.app.feature.notes.FakeNoteRepository()
    suspend fun source(title: String) = delegate.create(com.thoughts.app.domain.model.Note(
      title = title, bodyMarkdown = "Source text", origin = com.thoughts.app.domain.model.NoteOrigin.USER,
      createdAt = 1, updatedAt = 1, indexState = com.thoughts.app.domain.model.IndexState.INDEXED))
    val first = source("First"); val second = source("Second")
    val delayed = object : com.thoughts.app.domain.repository.NoteRepository by delegate {
      override suspend fun get(id: Long) = withContext(NonCancellable) {
        delay(if (id == first.id) 100 else 200); delegate.get(id)
      }
    }
    val generator = AskAnswerGenerator { flowOf(AskEvent.Completed("Answer", listOf(
      AskSource(first.id, first.title, listOf(1), "Source text"), AskSource(second.id, second.title, listOf(2), "Source text")))) }
    val vm = AskAiViewModel(generator, delayed); val opened = mutableListOf<Long>()
    val navigate: (Long) -> Unit = { opened += it; vm.clearSession() }
    vm.ask(); advanceUntilIdle(); vm.openSource(first.id, navigate); runCurrent()
    vm.openSource(second.id, navigate); runCurrent(); advanceUntilIdle()
    assertEquals(listOf(second.id), opened)
    assertEquals(AskAiUiState(), vm.uiState.value)
  }

  @Test fun completedSourceIdsAreCopiedAndRetainedWhileComposerChangesLanguageForNextQuestion() = runTest {
    val vm = model(); vm.ask("First", "en"); runCurrent()
    val chunkIds = mutableListOf(4L)
    events.send(AskEvent.Completed("Friday", listOf(AskSource(7, "Launch", chunkIds, "Friday"))))
    runCurrent(); chunkIds += 99L
    vm.editQuestion("Siguiente")
    assertEquals(listOf(4L), vm.uiState.value.sources.single().chunkIds)
    assertEquals("First", vm.uiState.value.question)
    assertEquals("en", vm.uiState.value.language)
    assertEquals("Friday", vm.uiState.value.answer)
    vm.submit("es", true); runCurrent()
    assertEquals(AskRequest("Siguiente", "es"), requests.last())
    assertTrue(vm.uiState.value.sources.isEmpty())
    vm.clearSession(); runCurrent()
  }

  @Test fun oldNoncooperativeSourceLookupCannotNavigateIntoAReplacementExchange() = runTest {
    val delegate = com.thoughts.app.feature.notes.FakeNoteRepository()
    val note = delegate.create(com.thoughts.app.domain.model.Note(title = "Launch", bodyMarkdown = "Friday",
      origin = com.thoughts.app.domain.model.NoteOrigin.USER, createdAt = 1, updatedAt = 1,
      indexState = com.thoughts.app.domain.model.IndexState.INDEXED))
    val slow = object : com.thoughts.app.domain.repository.NoteRepository by delegate {
      override suspend fun get(id: Long) = withContext(NonCancellable) { delay(100); note }
    }
    val vm = AskAiViewModel(AskAnswerGenerator { request -> flowOf(AskEvent.Completed(request.question,
      if (request.language == "en") listOf(AskSource(note.id, "Launch", listOf(1), "Friday")) else emptyList())) }, slow)
    val opened = mutableListOf<Long>()
    vm.ask("First", "en"); advanceUntilIdle(); vm.openSource(note.id, opened::add); runCurrent()
    vm.ask("Segunda", "es"); advanceUntilIdle()
    assertTrue(opened.isEmpty())
    assertEquals("Segunda", vm.uiState.value.answer)
    assertEquals("es", vm.uiState.value.language)
    assertTrue(vm.uiState.value.sources.isEmpty())
    assertFalse(vm.uiState.value.sourceUnavailable)
    vm.clearSession(); runCurrent()
  }

}
