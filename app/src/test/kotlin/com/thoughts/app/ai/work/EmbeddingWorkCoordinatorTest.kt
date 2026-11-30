package com.thoughts.app.ai.work

import com.thoughts.app.ai.indexing.EmbedFailure
import com.thoughts.app.ai.indexing.EmbedOutcome
import com.thoughts.app.ai.indexing.EmbedResult
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class EmbeddingWorkCoordinatorTest {
  private fun note(id: Long, state: IndexState = IndexState.CHUNKED, time: Long = id) =
    Note(id, "title", "body", NoteOrigin.USER, 0, time, indexState = state)

  @Test fun missingPackKeepsChunkedAndNeverCallsEmbedder() = runTest {
    val note = note(1)
    var calls = 0
    val coordinator = EmbeddingWorkCoordinator({ false }, { calls++; error("must not embed") }, { listOf(note) }, {})
    assertEquals(EmbeddingWorkResult.FAILURE, coordinator.note(note.id, 0))
    assertEquals(IndexState.CHUNKED, note.indexState)
    assertEquals(0, calls)
  }

  @Test fun transientRetryRemainsIndependentOfAnotherNotesSuccessAndHasThreeTotalAttempts() = runTest {
    val coordinator = EmbeddingWorkCoordinator({ true }, { id ->
      if (id == 1L) EmbedResult(EmbedOutcome.FAILED, failure = EmbedFailure.TRANSIENT)
      else EmbedResult(EmbedOutcome.INDEXED)
    }, { emptyList() }, {})
    assertEquals(EmbeddingWorkResult.RETRY, coordinator.note(1, 0))
    assertEquals(EmbeddingWorkResult.SUCCESS, coordinator.note(2, 0))
    assertEquals(EmbeddingWorkResult.RETRY, coordinator.note(1, 1))
    assertEquals(EmbeddingWorkResult.FAILURE, coordinator.note(1, 2))
  }

  @Test fun backlogIsFiniteCompleteSortedAndKeepsExistingRetryChains() = runTest {
    val requests = linkedMapOf(1L to "existing retry attempt1")
    val enqueued = mutableListOf<Long>()
    val coordinator = EmbeddingWorkCoordinator({ error("discovery must not load") },
      { error("discovery must not embed") },
      { (60L downTo 1L).map { note(it, time = it / 2) } + note(61, IndexState.FAILED) },
      { id -> enqueued += id; requests.putIfAbsent(id, "new") })
    assertEquals(EmbeddingWorkResult.SUCCESS, coordinator.backlog())
    assertEquals((1L..60L).toList(), enqueued)
    assertEquals("existing retry attempt1", requests[1])
    assertFalse(requests.containsKey(61))
  }

  @Test fun cancellationPropagatesDuringDispatch() = runTest {
    val coordinator = EmbeddingWorkCoordinator({ true }, { error("unused") }, { listOf(note(1), note(2)) },
      { throw CancellationException("cancel dispatch") })
    try { coordinator.backlog(); fail("Expected cancellation") }
    catch (expected: CancellationException) { assertEquals("cancel dispatch", expected.message) }
  }
}
