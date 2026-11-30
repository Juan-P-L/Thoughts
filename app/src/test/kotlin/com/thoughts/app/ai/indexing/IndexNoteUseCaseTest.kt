package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.notes.FakeNoteRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndexNoteUseCaseTest {

  private val notes = FakeNoteRepository()
  private val chunks = FakeChunkRepository()
  private val manifests = FakeIndexManifestRepository()
  private var now = 9_000L

  private fun useCase() =
    IndexNoteUseCase(
      noteRepository = notes,
      chunkRepository = chunks,
      indexManifestRepository = manifests,
      chunker = NoteChunker(),
      clock = { now },
    )

  @Test
  fun aNonBlankNoteMovesStaleToIndexingToChunked() = runTest {
    val stored = notes.create(note(words(600), IndexState.STALE))

    val result = useCase().invoke(stored.id)

    assertEquals(IndexOutcome.CHUNKED, result.outcome)
    assertTrue(result.chunkCount > 1)
    assertEquals(IndexState.CHUNKED, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING, IndexState.CHUNKED), notes.recordedIndexStates)
    assertFalse(notes.recordedIndexStates.contains(IndexState.INDEXED))
    assertEquals(result.chunkCount, chunks.replaced.getValue(stored.id).size)
    chunks.replaced.getValue(stored.id).forEach { chunk ->
      assertEquals(IndexState.CHUNKED, notes.get(stored.id)?.indexState)
      assertTrue(stored.bodyMarkdown.substring(chunk.startOffset, chunk.endOffset) == chunk.text)
    }
  }

  @Test
  fun chunksAreWrittenThroughTheRepositoryWithTheChunkerVersion() = runTest {
    val stored = notes.create(note("${words(60)}\n\n${words(260)}", IndexState.STALE))

    useCase().invoke(stored.id)

    val written = chunks.replaced.getValue(stored.id)
    assertTrue(written.size > 1)
    assertTrue(written.all { it.indexVersion == NoteChunker.CHUNKER_VERSION })
    assertEquals(written.indices.toList(), written.map { it.ordinal })
  }

  @Test
  fun aBlankBodyDeletesChunksAndSetsNotIndexedWithoutTouchingTheManifest() = runTest {
    val stored = notes.create(note("   \n\t ", IndexState.NOT_INDEXED))
    chunks.replaced[stored.id] = listOf(sampleChunk(stored.id))

    val result = useCase().invoke(stored.id)

    assertEquals(IndexOutcome.NOT_INDEXED, result.outcome)
    assertEquals(listOf(stored.id), chunks.deleted)
    assertNull(chunks.replaced[stored.id])
    assertEquals(IndexState.NOT_INDEXED, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.NOT_INDEXED), notes.recordedIndexStates)
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun aMissingOrDeletedNoteIsSkipped() = runTest {
    assertEquals(IndexOutcome.SKIPPED, useCase().invoke(404).outcome)

    val stored = notes.create(note(words(20), IndexState.CHUNKED))
    notes.softDelete(stored.id, deletedAt = 500)

    assertEquals(IndexOutcome.SKIPPED, useCase().invoke(stored.id).outcome)
    assertTrue(notes.recordedIndexStates.isEmpty())
    assertTrue(chunks.replaced.isEmpty())
  }

  @Test
  fun anEditDuringThePassLeavesTheNoteStaleAndStopsTheChunkedWrite() = runTest {
    val stored = notes.create(note(words(120), IndexState.STALE))
    chunks.onReplace = {
      notes.update(
        notes.get(stored.id)!!.copy(
          bodyMarkdown = words(80),
          updatedAt = 2_000,
          indexState = IndexState.STALE,
        ),
      )
    }

    val result = useCase().invoke(stored.id)

    assertEquals(IndexOutcome.SUPERSEDED, result.outcome)
    assertEquals(IndexState.STALE, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING), notes.recordedIndexStates)
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun aChunkWriteFailureMarksTheNoteFailed() = runTest {
    val stored = notes.create(note(words(120), IndexState.STALE))
    chunks.failReplace = true

    val result = useCase().invoke(stored.id)

    assertEquals(IndexOutcome.FAILED, result.outcome)
    assertEquals(IndexState.FAILED, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING, IndexState.FAILED), notes.recordedIndexStates)
  }

  @Test
  fun aFailureAfterAnEditDoesNotOverwriteTheNewerState() = runTest {
    val stored = notes.create(note(words(120), IndexState.STALE))
    chunks.failReplace = true
    chunks.onReplace = {
      notes.update(
        notes.get(stored.id)!!.copy(
          bodyMarkdown = words(80),
          updatedAt = 2_000,
          indexState = IndexState.STALE,
        ),
      )
    }

    val result = useCase().invoke(stored.id)

    assertEquals(IndexOutcome.SUPERSEDED, result.outcome)
    assertEquals(IndexState.STALE, notes.get(stored.id)?.indexState)
  }

  @Test
  fun theManifestRecordsTheChunkVersionAndPreservesPendingMarkers() = runTest {
    manifests.manifest =
      IndexManifest(
        embeddingModelId = "embeddinggemma-300m",
        chunkingVersion = 0,
        lexicalScorerVersion = 2,
        hnswIndexVersion = 3,
        lastFullIndexAt = 42,
      )
    val stored = notes.create(note(words(120), IndexState.STALE))
    now = 12_345

    useCase().invoke(stored.id)

    val written = manifests.upserts.single()
    assertEquals("embeddinggemma-300m", written.embeddingModelId)
    assertEquals(NoteChunker.CHUNKER_VERSION, written.chunkingVersion)
    assertEquals(2, written.lexicalScorerVersion)
    assertEquals(3, written.hnswIndexVersion)
    assertEquals(42L, written.lastFullIndexAt)
    assertEquals(12_345L, written.lastIndexedNoteAt)
  }

  @Test
  fun theManifestDefaultsMeanEmbeddingsAndLexicalMetadataAreNotBuiltYet() = runTest {
    val stored = notes.create(note(words(20), IndexState.STALE))
    now = 77

    useCase().invoke(stored.id)

    val written = manifests.upserts.single()
    assertEquals("", written.embeddingModelId)
    assertEquals(NoteChunker.CHUNKER_VERSION, written.chunkingVersion)
    assertEquals(0, written.lexicalScorerVersion)
    assertEquals(0, written.hnswIndexVersion)
    assertNull(written.lastFullIndexAt)
    assertEquals(77L, written.lastIndexedNoteAt)
  }

  private fun note(bodyMarkdown: String, indexState: IndexState): Note =
    Note(
      title = "Note",
      bodyMarkdown = bodyMarkdown,
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = 1_000,
      indexState = indexState,
    )

  @Test
  fun chunkWriterUsesTheLatestManifestInsideTheAtomicTransform() = runTest {
    manifests.beforeUpdate = {
      manifests.manifest = IndexManifest("new-version", 0, 5, 7, 42, 1)
    }
    val stored = notes.create(note(words(20), IndexState.STALE))
    now = 99
    useCase().invoke(stored.id)
    assertEquals(IndexManifest("new-version", NoteChunker.CHUNKER_VERSION, 5, 7, 42, 99), manifests.manifest)
  }

  private fun sampleChunk(noteId: Long) =
    Chunk(
      noteId = noteId,
      ordinal = 0,
      text = "old chunk",
      startOffset = 0,
      endOffset = 9,
      contentHash = "old",
      indexVersion = 1,
    )

  private fun words(count: Int): String =
    (1..count).joinToString(" ") { "word$it" }
}
