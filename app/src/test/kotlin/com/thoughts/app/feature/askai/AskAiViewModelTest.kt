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
}
