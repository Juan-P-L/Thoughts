package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.embedding.EmbeddingUnavailableException
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.notes.FakeNoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbedNoteUseCaseTest {

  private val notes = FakeNoteRepository()
  private val chunks = FakeChunkRepository()
  private val embeddings = FakeEmbeddingRepository()
  private val manifests = FakeIndexManifestRepository()
  private val embedder = FakeTextEmbedder()
  private var now = 9_000L

  private fun useCase(embeddingModelVersion: String = MODEL_ID) =
    EmbedNoteUseCase(
      noteRepository = notes,
      chunkRepository = chunks,
      embeddingRepository = embeddings,
      indexManifestRepository = manifests,
      textEmbedder = embedder,
      embeddingModelVersion = embeddingModelVersion,
      clock = { now },
    )

  @Test
  fun aChunkedNoteBecomesIndexedWithOneVectorPerChunk() = runTest {
    val stored = seedChunkedNote(chunkCount = 3)

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.INDEXED, result.outcome)
    assertEquals(3, result.chunkCount)
    assertEquals(IndexState.INDEXED, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING, IndexState.INDEXED), notes.recordedIndexStates)
    assertEquals(listOf(100L, 101L, 102L), embeddings.puts.map { it.chunkId })
    embeddings.puts.forEach { embedding ->
      assertEquals(MODEL_ID, embedding.modelId)
      assertEquals(EMBEDDING_DIMENSIONS, embedding.dimensions)
      assertEquals(EMBEDDING_DIMENSIONS, embedding.vector.size)
      assertEquals(now, embedding.createdAt)
    }
  }

  @Test
  fun chunksAreEmbeddedInOrdinalOrderAsDocumentsCarryingTheNoteTitle() = runTest {
    val stored = seedChunkedNote(title = "Launch plan", chunkCount = 3)
    // Force an out-of-order read so the use case has to sort.
    chunks.replaced[stored.id] = chunks.replaced.getValue(stored.id).reversed()

    useCase().invoke(stored.id)

    assertEquals(listOf("chunk 0 text", "chunk 1 text", "chunk 2 text"), embedder.inputs.map { it.text })
    assertTrue(embedder.inputs.all { it.role == EmbeddingRole.DOCUMENT })
    assertTrue(embedder.inputs.all { it.title == "Launch plan" })
  }

  @Test
  fun theManifestRecordsTheEmbeddingAndHnswMarkers() = runTest {
    val stored = seedChunkedNote()
    now = 12_345

    useCase().invoke(stored.id)

    val written = manifests.upserts.single()
    assertEquals(MODEL_ID, written.embeddingModelId)
    assertEquals(EmbedNoteUseCase.HNSW_INDEX_VERSION, written.hnswIndexVersion)
    assertEquals(NoteChunker.CHUNKER_VERSION, written.chunkingVersion)
    assertEquals(0, written.lexicalScorerVersion)
    assertEquals(12_345L, written.lastIndexedNoteAt)
    assertNull(written.lastFullIndexAt)
  }

  @Test
  fun existingLexicalAndFullRebuildMarkersArePreservedNotInvented() = runTest {
    manifests.manifest =
      IndexManifest(
        embeddingModelId = "older-model",
        chunkingVersion = 4,
        lexicalScorerVersion = 2,
        hnswIndexVersion = 1,
        lastFullIndexAt = 42,
      )
    val stored = seedChunkedNote()

    useCase().invoke(stored.id)

    val written = manifests.upserts.single()
    assertEquals(MODEL_ID, written.embeddingModelId)
    assertEquals(4, written.chunkingVersion)
    assertEquals(2, written.lexicalScorerVersion)
    assertEquals(42L, written.lastFullIndexAt)
  }

  @Test
  fun aMissingDeletedBlankOrAlreadyIndexedNoteIsSkippedWithoutWrites() = runTest {
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(404).outcome)

    val deleted = seedChunkedNote()
    notes.softDelete(deleted.id, deletedAt = 500)
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(deleted.id).outcome)

    val blank = seedChunkedNote(body = "   \n\t ")
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(blank.id).outcome)

    val stale = seedChunkedNote(state = IndexState.STALE)
    val notIndexed = seedChunkedNote(state = IndexState.NOT_INDEXED)
    val indexed = seedChunkedNote(state = IndexState.INDEXED)
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(stale.id).outcome)
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(notIndexed.id).outcome)
    assertEquals(EmbedOutcome.SKIPPED, useCase().invoke(indexed.id).outcome)

    assertTrue(embedder.inputs.isEmpty())
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
    assertTrue(notes.recordedIndexStates.isEmpty())
  }

  @Test
  fun aChunkedNoteWithoutChunksIsSkippedWithoutAStateWrite() = runTest {
    val stored = seedChunkedNote(chunkCount = 0)

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.SKIPPED, result.outcome)
    assertEquals(IndexState.CHUNKED, notes.get(stored.id)?.indexState)
    assertTrue(notes.recordedIndexStates.isEmpty())
    assertTrue(embeddings.puts.isEmpty())
  }

  @Test
  fun aFailedNoteCanBeEmbeddedAgainByARetry() = runTest {
    val stored = seedChunkedNote(state = IndexState.FAILED)

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.INDEXED, result.outcome)
    assertEquals(IndexState.INDEXED, notes.get(stored.id)?.indexState)
  }

  @Test
  fun aWrongLengthVectorFailsAsUnavailableAndWritesNothing() = runTest {
    embedder.vector = { FloatArray(EMBEDDING_DIMENSIONS - 1) }
    val stored = seedChunkedNote()

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.FAILED, result.outcome)
    assertEquals(EmbedFailure.UNAVAILABLE, result.failure)
    assertEquals(IndexState.FAILED, notes.get(stored.id)?.indexState)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun aNonFiniteVectorFailsAsUnavailable() = runTest {
    embedder.vector = { FloatArray(EMBEDDING_DIMENSIONS) { Float.NaN } }
    val stored = seedChunkedNote()

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.FAILED, result.outcome)
    assertEquals(EmbedFailure.UNAVAILABLE, result.failure)
    assertTrue(embeddings.puts.isEmpty())
  }

  @Test
  fun aMissingCapabilityFailsAsUnavailable() = runTest {
    embedder.error = EmbeddingUnavailableException("The embedding pack is not installed")
    val stored = seedChunkedNote()

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.FAILED, result.outcome)
    assertEquals(EmbedFailure.UNAVAILABLE, result.failure)
    assertEquals(IndexState.FAILED, notes.get(stored.id)?.indexState)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun aStorageFailureIsRetryableAndStopsAtTheFirstFailingWrite() = runTest {
    embeddings.failPut = true
    val stored = seedChunkedNote()

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.FAILED, result.outcome)
    assertEquals(EmbedFailure.TRANSIENT, result.failure)
    assertEquals(IndexState.FAILED, notes.get(stored.id)?.indexState)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun anEditDuringEmbeddingSupersedesThePassAndKeepsTheNewerState() = runTest {
    val stored = seedChunkedNote()
    embedder.onEmbed = { _ ->
      notes.update(
        notes.get(stored.id)!!.copy(
          bodyMarkdown = "A newer body",
          updatedAt = 2_000,
          indexState = IndexState.STALE,
        ),
      )
    }

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.SUPERSEDED, result.outcome)
    assertEquals(IndexState.STALE, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING), notes.recordedIndexStates)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun replacedChunksSupersedeThePass() = runTest {
    val stored = seedChunkedNote()
    embedder.onEmbed = { _ ->
      chunks.replaced[stored.id] =
        listOf(chunks.replaced.getValue(stored.id).first().copy(id = 999, contentHash = "new"))
    }

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.SUPERSEDED, result.outcome)
    assertEquals(IndexState.INDEXING, notes.get(stored.id)?.indexState)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun aFailureAfterAnEditDoesNotOverwriteTheNewerState() = runTest {
    val stored = seedChunkedNote()
    embedder.onEmbed = { _ ->
      notes.update(
        notes.get(stored.id)!!.copy(
          bodyMarkdown = "A newer body",
          updatedAt = 2_000,
          indexState = IndexState.STALE,
        ),
      )
    }
    embedder.error = IllegalStateException("native failure")

    val result = useCase().invoke(stored.id)

    assertEquals(EmbedOutcome.SUPERSEDED, result.outcome)
    assertEquals(IndexState.STALE, notes.get(stored.id)?.indexState)
  }

  @Test
  fun cancellationIsRethrownAndLeavesTheNoteIndexing() = runTest {
    val cancellation = CancellationException("cancelled")
    embedder.error = cancellation
    val stored = seedChunkedNote()

    val thrown = runCatching { useCase().invoke(stored.id) }.exceptionOrNull()

    assertSame(cancellation, thrown)
    assertEquals(IndexState.INDEXING, notes.get(stored.id)?.indexState)
    assertEquals(listOf(IndexState.INDEXING), notes.recordedIndexStates)
    assertTrue(embeddings.puts.isEmpty())
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test
  fun thePinnedVersionDoesNotReplaceTheStableVectorModelFamily() = runTest {
    val stored = seedChunkedNote(chunkCount = 1)

    useCase(embeddingModelVersion = "embeddinggemma-300m-task-v1").invoke(stored.id)

    assertEquals(MODEL_ID, embeddings.puts.single().modelId)
    assertEquals("embeddinggemma-300m-task-v1", manifests.upserts.single().embeddingModelId)
  }

  @Test
  fun embeddingWriterUsesTheLatestManifestInsideTheAtomicTransform() = runTest {
    manifests.beforeUpdate = {
      manifests.manifest = IndexManifest("old-version", 4, 5, 0, 42, 1)
    }
    val stored = seedChunkedNote(chunkCount = 1)
    useCase(embeddingModelVersion = "new-version").invoke(stored.id)
    val written = manifests.manifest!!
    assertEquals("new-version", written.embeddingModelId)
    assertEquals(4, written.chunkingVersion)
    assertEquals(5, written.lexicalScorerVersion)
    assertEquals(1, written.hnswIndexVersion)
    assertEquals(42L, written.lastFullIndexAt)
  }

  private suspend fun seedChunkedNote(
    title: String = "Launch",
    body: String = "The launch review is on Friday.",
    state: IndexState = IndexState.CHUNKED,
    chunkCount: Int = 2,
  ): Note {
    val note = notes.create(note(title, body, state))
    chunks.replaced[note.id] =
      (0 until chunkCount).map { index ->
        Chunk(
          id = 100L + index,
          noteId = note.id,
          ordinal = index,
          text = "chunk $index text",
          startOffset = index * 10,
          endOffset = index * 10 + "chunk $index text".length,
          contentHash = "hash-$index",
          indexVersion = NoteChunker.CHUNKER_VERSION,
        )
      }
    return note
  }

  private fun note(title: String, bodyMarkdown: String, indexState: IndexState): Note =
    Note(
      title = title,
      bodyMarkdown = bodyMarkdown,
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = 1_000,
      indexState = indexState,
    )

  private companion object {
    const val MODEL_ID = "embeddinggemma-300m"
  }
}
