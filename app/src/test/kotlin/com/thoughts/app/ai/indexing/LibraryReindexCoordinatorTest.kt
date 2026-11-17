package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.index.ReindexFailure
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.notes.FakeNoteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryReindexCoordinatorTest {
  private val notes = FakeNoteRepository()
  private val manifests = FakeIndexManifestRepository()
  private val stages = IndexStageRunner()
  private suspend fun seed() = notes.create(Note(title = "Fixture", bodyMarkdown = "A fact", origin = NoteOrigin.USER, createdAt = 1, updatedAt = 1, indexState = IndexState.NOT_INDEXED))
  private fun coordinator(scope: CoroutineScope, preflight: suspend () -> Boolean = { true },
    chunk: suspend (Long) -> IndexResult = { IndexResult(IndexOutcome.CHUNKED) },
    embed: suspend (Long) -> EmbedResult = { id ->
      notes.setIndexStateIfBodyUnchanged(id, notes.get(id)!!.bodyMarkdown, IndexState.INDEXED)
      manifests.upsert(IndexManifest("fixture", 1, 3, 1, null, 10))
      EmbedResult(EmbedOutcome.INDEXED)
    }) = LibraryReindexCoordinator(scope, notes, manifests, stages, preflight, chunk, embed) { 20 }

  @Test fun progressWaitsForOutcomesAndSharedStagesSerializeCompetingWorkThenReleaseBetweenNotes() = runTest {
    seed(); seed()
    val gate = CompletableDeferred<Unit>()
    val events = mutableListOf<String>()
    val run = coordinator(this, chunk = { id -> events += "chunk$id"; if (id == 1L) gate.await(); IndexResult(IndexOutcome.CHUNKED) },
      embed = { id -> events += "embed$id"; EmbedResult(EmbedOutcome.INDEXED) })
    run.start(); runCurrent()
    assertEquals(0, run.state.value.processed)
    assertFalse(run.start())
    launch { stages.run { events += "worker" } }
    launch { stages.run { events += "editor" } }
    runCurrent(); assertEquals(listOf("chunk1"), events)
    gate.complete(Unit); advanceUntilIdle()
    assertEquals(listOf("chunk1", "embed1", "worker", "editor", "chunk2", "embed2"), events)
    assertEquals(2, run.state.value.processed)
  }

  @Test fun ordinaryPerNoteThrowContinuesAndNeverAdvancesFullTimestamp() = runTest {
    seed(); seed(); seed()
    val run = coordinator(this, chunk = { id -> if (id == 2L) error("private content must not be surfaced"); IndexResult(IndexOutcome.CHUNKED) })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.FAILED, run.state.value.phase)
    assertEquals(ReindexFailure.OPERATION_FAILED, run.state.value.failure)
    assertEquals(3, run.state.value.processed)
    assertEquals(2, run.state.value.indexed)
    assertEquals(1, run.state.value.failed)
    assertEquals(IndexState.FAILED, notes.get(2)!!.indexState)
    assertNull(manifests.get()!!.lastFullIndexAt)
    assertTrue(run.start()); advanceUntilIdle()
  }

  @Test fun preflightAndRepositoryThrowsAlwaysReleaseAdmission() = runTest {
    seed()
    var broken = true
    val run = coordinator(this, preflight = { if (broken) error("hidden"); true })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexFailure.OPERATION_FAILED, run.state.value.failure)
    broken = false
    assertTrue(run.start()); advanceUntilIdle()
    assertEquals(ReindexPhase.COMPLETED, run.state.value.phase)
  }

  @Test fun cancellationBeforeJobStartsAndInsideChunkCanRestartWithoutCancellingOtherWork() = runTest {
    seed()
    val run = coordinator(this, chunk = { awaitCancellation() })
    run.start(); run.cancel(); advanceUntilIdle()
    assertEquals(ReindexPhase.CANCELLED, run.state.value.phase)
    assertTrue(run.start()); runCurrent()
    run.cancel(); assertFalse(run.start()); advanceUntilIdle()
    assertEquals(ReindexPhase.CANCELLED, run.state.value.phase)
    assertEquals(IndexState.STALE, notes.get(1)!!.indexState)
    var other = false
    launch { stages.run { other = true } }; advanceUntilIdle(); assertTrue(other)
  }

  @Test fun ordinaryFailureContinuesNextNoteAndCanRetryWithoutAdvancingFullMarker() = runTest {
    seed(); seed()
    manifests.upsert(IndexManifest("pin", 1, 7, 1, 6, 8))
    val seen = mutableListOf<Long>()
    val run = coordinator(this, chunk = { id ->
      seen += id
      if (id == 1L) error("private data")
      IndexResult(IndexOutcome.CHUNKED)
    }, embed = { EmbedResult(EmbedOutcome.INDEXED) })
    run.start(); advanceUntilIdle()
    assertEquals(listOf(1L, 2L), seen)
    assertEquals(2, run.state.value.processed)
    assertEquals(1, run.state.value.failed)
    assertEquals(1, run.state.value.indexed)
    assertEquals(ReindexPhase.FAILED, run.state.value.phase)
    assertEquals(6L, manifests.get()!!.lastFullIndexAt)
    assertTrue(run.start()); advanceUntilIdle()
    assertFalse(run.state.value.active)
  }

  @Test fun sourceExceptionEndsRunAndReleasesAdmissionForRetry() = runTest {
    var fail = true
    val run = coordinator(this, preflight = { if (fail) error("private storage") else true })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.FAILED, run.state.value.phase)
    fail = false
    assertTrue(run.start()); advanceUntilIdle()
    assertEquals(ReindexPhase.NO_WORK, run.state.value.phase)
  }

  @Test fun disappearingSetupStopsFiniteBatchWithActionableFailure() = runTest {
    seed(); seed(); seed()
    var calls = 0
    val run = coordinator(this, preflight = { ++calls <= 2 })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexFailure.SETUP_REQUIRED, run.state.value.failure)
    assertEquals(1, run.state.value.processed)
    assertEquals(3, run.state.value.total)
    assertNull(manifests.get()!!.lastFullIndexAt)
  }

  @Test fun titleEditDuringChunkFailureIsSupersededRatherThanFailureOfNewRevision() = runTest {
    val initial = seed()
    val run = coordinator(this, chunk = {
      notes.update(initial.copy(title = "New title", updatedAt = 2, indexState = IndexState.FAILED))
      IndexResult(IndexOutcome.FAILED)
    })
    run.start(); advanceUntilIdle()
    assertEquals(1, run.state.value.superseded)
    assertEquals(0, run.state.value.failed)
    assertEquals(IndexState.STALE, notes.get(initial.id)!!.indexState)
  }

  @Test fun unavailableNativeOutcomeCountsTheFailedAttemptBeforeStoppingRemainingNotes() = runTest {
    seed(); seed(); seed()
    val run = coordinator(this, embed = { EmbedResult(EmbedOutcome.FAILED, failure = EmbedFailure.UNAVAILABLE) })
    run.start(); advanceUntilIdle()
    assertEquals(3, run.state.value.total)
    assertEquals(1, run.state.value.processed)
    assertEquals(1, run.state.value.failed)
    assertEquals(ReindexFailure.SETUP_REQUIRED, run.state.value.failure)
    assertEquals(ReindexPhase.FAILED, run.state.value.phase)
  }

  @Test fun titleEditDuringEmbedIsSupersededAndFinalMembershipChangePreventsFullTimestamp() = runTest {
    val note = seed()
    val run = coordinator(this, embed = { id ->
      notes.update(note.copy(title = "new", updatedAt = 2, indexState = IndexState.STALE))
      seed()
      EmbedResult(EmbedOutcome.SUPERSEDED)
    })
    run.start(); advanceUntilIdle()
    assertEquals(1, run.state.value.total)
    assertEquals(1, run.state.value.superseded)
    assertNull(manifests.get())
  }
}
