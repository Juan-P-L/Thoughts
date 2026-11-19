package com.thoughts.app.ai.indexing

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryReindexPersistenceTest : ObjectBoxTestBase() {
  private val stages = IndexStageRunner()
  private fun coordinator(scope: CoroutineScope, embedder: TextEmbedder = FakeTextEmbedder(),
    preflight: suspend () -> Boolean = { true },
    clock: () -> Long = { 40 },
    runNotes: NoteRepository = noteRepository(),
  ): LibraryReindexCoordinator {
    val chunk = IndexNoteUseCase(noteRepository(), chunkRepository(), indexManifestRepository(), NoteChunker()) { 20 }
    val embed = EmbedNoteUseCase(noteRepository(), chunkRepository(), embeddingRepository(), indexManifestRepository(), embedder, "pinned-test") { 30 }
    return LibraryReindexCoordinator(scope, runNotes, indexManifestRepository(), stages, preflight, chunk::invoke, embed::invoke, clock = clock)
  }

  @Test fun cancelBeforeCompletionAdmissionKeepsPreviousFullTimestamp() = runTest {
    val notes = noteRepository()
    notes.create(note())
    indexManifestRepository().upsert(IndexManifest("old", 1, 7, 1, 9, 10))
    lateinit var run: LibraryReindexCoordinator
    var snapshots = 0
    val runNotes = object : NoteRepository by notes {
      override suspend fun listActive(): List<Note> {
        val result = notes.listActive()
        if (++snapshots == 2) run.cancel() // Final comparison, immediately before admission.
        return result
      }
    }
    var clockCalls = 0
    run = coordinator(this, clock = { clockCalls++; 40 }, runNotes = runNotes)
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.CANCELLED, run.state.value.phase)
    assertEquals(0, clockCalls)
    assertEquals(9L, indexManifestRepository().get()!!.lastFullIndexAt)
    assertTrue(run.start()); advanceUntilIdle() // Ownership was released for another request.
    assertEquals(ReindexPhase.COMPLETED, run.state.value.phase)
  }

  @Test fun cancelFromClockAfterCompletionAdmissionCannotRelabelCommittedRunCancelled() = runTest {
    noteRepository().create(note())
    indexManifestRepository().upsert(IndexManifest("old", 1, 7, 1, 9, 10))
    lateinit var run: LibraryReindexCoordinator
    run = coordinator(this, clock = {
      run.cancel() // Reproduces the validator's race after the old last cancellation check.
      assertFalse(run.start())
      assertEquals(ReindexPhase.RUNNING, run.state.value.phase)
      40
    })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.COMPLETED, run.state.value.phase)
    assertEquals(40L, indexManifestRepository().get()!!.lastFullIndexAt)
    run.cancel()
    assertEquals(ReindexPhase.COMPLETED, run.state.value.phase)
    reopenStore()
    assertEquals(40L, indexManifestRepository().get()!!.lastFullIndexAt)
  }

  @Test fun rebuildsMoreThanBacklogCapIncludingIndexedAndPreservesContentAndManifestOwnership() = runTest {
    val notes = noteRepository()
    val original = (0 until 57).map { i -> notes.create(note(title = "Note $i", bodyMarkdown = "Fact $i about the library.", indexState = IndexState.INDEXED)
      .copy(origin = if (i == 0) NoteOrigin.AI else NoteOrigin.USER, aiResultId = if (i == 0) 91 else null)) }
    val tag = tagRepository().create(tag())
    noteTagRepository().add(original.first().id, tag.id, 100)
    val manifest = indexManifestRepository()
    manifest.upsert(IndexManifest("old", 1, 7, 1, 9, 10))
    val embedder = FakeTextEmbedder()
    val run = coordinator(this, embedder)
    assertTrue(run.start())
    assertFalse(run.start())
    advanceUntilIdle()
    assertEquals(ReindexPhase.COMPLETED, run.state.value.phase)
    assertEquals(57, run.state.value.total)
    assertEquals(57, run.state.value.processed)
    assertEquals(57, run.state.value.indexed)
    assertEquals(57, embedder.inputs.size)
    original.forEach { initial ->
      assertEquals(initial.copy(indexState = IndexState.INDEXED), notes.get(initial.id))
      val chunks = chunkRepository().getForNote(initial.id)
      assertTrue(chunks.isNotEmpty())
      chunks.forEach { assertEquals(768, embeddingRepository().getByChunkAndModel(it.id, "embeddinggemma-300m")!!.vector.size) }
    }
    assertEquals(listOf(tag), noteTagRepository().tagsForNote(original.first().id))
    assertEquals(IndexManifest("pinned-test", NoteChunker.CHUNKER_VERSION, 7, EmbedNoteUseCase.HNSW_INDEX_VERSION, 40, 30), manifest.get())
    reopenStore()
    assertEquals(40L, indexManifestRepository().get()!!.lastFullIndexAt)
    assertEquals(57, noteRepository().listActive().count { it.indexState == IndexState.INDEXED })
  }

  @Test fun emptyBlankDeletedAreNoWorkAndNeverAdvanceTimestamp() = runTest {
    val notes = noteRepository()
    notes.create(note(bodyMarkdown = "  "))
    val deleted = notes.create(note())
    notes.softDelete(deleted.id, 2)
    val run = coordinator(this)
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.NO_WORK, run.state.value.phase)
    assertEquals(0, run.state.value.total)
    assertNull(indexManifestRepository().get())
    assertTrue(chunkRepository().getForNote(deleted.id).isEmpty())
  }

  @Test fun failedPreflightDoesNotChangeIndexedDataOrCallNativePort() = runTest {
    val initial = noteRepository().create(note(indexState = IndexState.INDEXED))
    val chunks = chunkRepository().replaceForNote(initial.id, listOf(chunk(initial.id)))
    val embedder = FakeTextEmbedder()
    val run = coordinator(this, embedder, preflight = { false })
    run.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.FAILED, run.state.value.phase)
    assertEquals(com.thoughts.app.domain.index.ReindexFailure.SETUP_REQUIRED, run.state.value.failure)
    assertEquals(initial, noteRepository().get(initial.id))
    assertEquals(chunks, chunkRepository().getForNote(initial.id))
    assertTrue(embedder.inputs.isEmpty())
    assertNull(indexManifestRepository().get())
  }

  @Test fun concurrentEditDeleteAndNewNoteDoNotExtendSnapshotOrAdvanceFullTimestamp() = runTest {
    val notes = noteRepository()
    val first = notes.create(note(title = "first"))
    val changed = notes.create(note(title = "changed"))
    val deleted = notes.create(note(title = "deleted"))
    val gate = CompletableDeferred<Unit>()
    val entered = CompletableDeferred<Unit>()
    val embedder = object : TextEmbedder {
      override suspend fun embed(input: EmbeddingInput): FloatArray {
        entered.complete(Unit); gate.await()
        return FloatArray(768) { if (it == 0) 1f else 0f }
      }
    }
    val run = coordinator(this, embedder)
    run.start(); runCurrent(); assertTrue(entered.isCompleted)
    val edited = notes.update(changed.copy(title = "new title", bodyMarkdown = "new content", updatedAt = 900, indexState = IndexState.STALE))
    notes.softDelete(deleted.id, 5)
    val added = notes.create(note(title = "later"))
    assertEquals(0, run.state.value.processed)
    gate.complete(Unit); advanceUntilIdle()
    assertEquals(3, run.state.value.total)
    assertEquals(3, run.state.value.processed)
    assertEquals(1, run.state.value.indexed)
    assertEquals(2, run.state.value.superseded)
    assertEquals(edited, notes.get(changed.id))
    assertEquals(added, notes.get(added.id))
    assertTrue(chunkRepository().getForNote(deleted.id).isEmpty())
    assertEquals(IndexState.INDEXED, notes.get(first.id)!!.indexState)
    assertNull(indexManifestRepository().get()!!.lastFullIndexAt)
  }

  @Test fun titleOnlyEditWhileNativePortSuspendsKeepsNewRevisionStaleAndNoFullMarker() = runTest {
    val notes = noteRepository()
    val initial = notes.create(note())
    val embedder = object : TextEmbedder {
      override suspend fun embed(input: EmbeddingInput): FloatArray {
        notes.update(initial.copy(title = "Changed title", updatedAt = 200, indexState = IndexState.STALE))
        return FloatArray(768) { if (it == 0) 1f else 0f }
      }
    }
    val run = coordinator(this, embedder)
    run.start(); advanceUntilIdle()
    assertEquals(1, run.state.value.superseded)
    assertEquals(IndexState.STALE, notes.get(initial.id)!!.indexState)
    assertEquals("Changed title", notes.get(initial.id)!!.title)
    assertEquals(200L, notes.get(initial.id)!!.updatedAt)
    assertNull(indexManifestRepository().get()!!.lastFullIndexAt)
  }

  @Test fun cancellationDuringRealEmbeddingLeavesRetryableStateAndReleasesStageOwnership() = runTest {
    val initial = noteRepository().create(note())
    val entered = CompletableDeferred<Unit>()
    val embedder = object : TextEmbedder {
      override suspend fun embed(input: EmbeddingInput): FloatArray { entered.complete(Unit); kotlinx.coroutines.awaitCancellation() }
    }
    val run = coordinator(this, embedder)
    run.start(); runCurrent(); assertTrue(entered.isCompleted)
    run.cancel()
    assertEquals(ReindexPhase.CANCELLING, run.state.value.phase)
    assertFalse(run.start())
    advanceUntilIdle()
    assertEquals(ReindexPhase.CANCELLED, run.state.value.phase)
    assertEquals(IndexState.STALE, noteRepository().get(initial.id)!!.indexState)
    assertNull(indexManifestRepository().get()!!.lastFullIndexAt)
    val next = coordinator(this)
    assertTrue(next.start()); advanceUntilIdle()
    assertEquals(ReindexPhase.COMPLETED, next.state.value.phase)
    assertEquals(40L, indexManifestRepository().get()!!.lastFullIndexAt)
  }
}
