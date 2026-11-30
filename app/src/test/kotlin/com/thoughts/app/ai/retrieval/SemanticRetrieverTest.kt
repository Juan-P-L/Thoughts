package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.embedding.EmbeddingUnavailableException
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.retrieval.EmbeddingNeighbor
import java.util.concurrent.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class SemanticRetrieverTest {

  @Test
  fun theQuestionIsEmbeddedOnceAsAQueryWithoutTitle() = runTest {
    val embedder = RecordingTextEmbedder()
    val question = "When is the launch review?"

    retriever(embedder = embedder).search(question)

    assertEquals(listOf(EmbeddingInput(role = EmbeddingRole.QUERY, title = null, text = question)), embedder.inputs)
  }

  @Test
  fun storageIsAskedForTheBudgetAndHitsAreCappedAtTheLimit() = runTest {
    val neighbors = (1L..12L).map { chunkId ->
      EmbeddingNeighbor(
        embeddingId = chunkId,
        chunkId = chunkId,
        modelId = EMBEDDING_MODEL_ID,
        distance = chunkId / 100.0,
      )
    }
    val embeddingRepository = FixedNeighborEmbeddingRepository(neighbors)
    val chunkRepository = MapChunkRepository((1L..12L).map { retrievalChunk(id = it, noteId = 1) })
    val noteRepository = MapNoteRepository(listOf(retrievalNote(id = 1)))

    val result =
      retriever(
        embeddingRepository = embeddingRepository,
        chunkRepository = chunkRepository,
        noteRepository = noteRepository,
      ).search("question", limit = 3)

    assertEquals(12, embeddingRepository.requests.single().maxResults)
    assertEquals(listOf(1L, 2L, 3L), result.hits.map { hit -> hit.chunkId })
    assertEquals(12, result.examinedCandidates)
    assertTrue(result.candidateLimitReached)
  }

  @Test
  fun theBudgetIsMinLimitTimesFourAndFifty() = runTest {
    for ((limit, expected) in listOf(1 to 4, 8 to 32, 12 to 48, 20 to 50)) {
      val embeddingRepository = FixedNeighborEmbeddingRepository()

      retriever(embeddingRepository = embeddingRepository).search("question", limit = limit)

      assertEquals("limit=$limit", expected, embeddingRepository.requests.single().maxResults)
    }
  }

  @Test
  fun theDefaultLimitRequestsEightResults() = runTest {
    val embeddingRepository = FixedNeighborEmbeddingRepository()

    retriever(embeddingRepository = embeddingRepository).search("question")

    assertEquals(32, embeddingRepository.requests.single().maxResults)
  }

  @Test
  fun aFullBudgetIsReportedOnlyWhenTheStorageLimitWasConsumed() = runTest {
    val short = (1L..5L).map { chunkId ->
      EmbeddingNeighbor(chunkId, chunkId, EMBEDDING_MODEL_ID, chunkId / 100.0)
    }
    val shortResult = retriever(
      embeddingRepository = FixedNeighborEmbeddingRepository(short),
      chunkRepository = MapChunkRepository((1L..5L).map { retrievalChunk(id = it, noteId = 1) }),
      noteRepository = MapNoteRepository(listOf(retrievalNote(id = 1))),
    ).search("question", limit = 3)

    assertEquals(5, shortResult.examinedCandidates)
    assertFalse(shortResult.candidateLimitReached)
  }

  @Test
  fun anEmptyIndexReturnsNoHitsWithoutQueryingSources() = runTest {
    val embedder = RecordingTextEmbedder()
    val chunkRepository = MapChunkRepository()
    val noteRepository = MapNoteRepository()

    val result =
      retriever(
        embedder = embedder,
        chunkRepository = chunkRepository,
        noteRepository = noteRepository,
      ).search("question")

    assertTrue(result.hits.isEmpty())
    assertEquals(0, result.examinedCandidates)
    assertFalse(result.candidateLimitReached)
    assertEquals(1, embedder.inputs.size)
    assertTrue(chunkRepository.idRequests.isEmpty())
    assertTrue(noteRepository.idRequests.isEmpty())
  }

  @Test
  fun deletedSupersededOmnichunkAndMissingSourcesAreDropped() = runTest {
    val liveNote = retrievalNote(id = 1, title = "Live")
    val staleNote = retrievalNote(id = 2, indexState = IndexState.STALE)
    val deletedNote = retrievalNote(id = 3, deletedAt = 500)
    val liveChunk = retrievalChunk(id = 11, noteId = 1, text = "live text")
    val staleChunk = retrievalChunk(id = 12, noteId = 2)
    val deletedChunk = retrievalChunk(id = 13, noteId = 3)
    val orphanChunk = retrievalChunk(id = 14, noteId = 999)
    val neighbors = listOf(
      EmbeddingNeighbor(1, 11, EMBEDDING_MODEL_ID, 0.1),
      EmbeddingNeighbor(2, 12, EMBEDDING_MODEL_ID, 0.2),
      EmbeddingNeighbor(3, 13, EMBEDDING_MODEL_ID, 0.3),
      EmbeddingNeighbor(4, 14, EMBEDDING_MODEL_ID, 0.4),
      EmbeddingNeighbor(5, 15, EMBEDDING_MODEL_ID, 0.5),
    )
    val chunkRepository =
      MapChunkRepository(listOf(liveChunk, staleChunk, deletedChunk, orphanChunk))
    val noteRepository = MapNoteRepository(listOf(liveNote, staleNote, deletedNote))

    val result =
      retriever(
        embeddingRepository = FixedNeighborEmbeddingRepository(neighbors),
        chunkRepository = chunkRepository,
        noteRepository = noteRepository,
      ).search("question")

    assertEquals(listOf(11L), result.hits.map { hit -> hit.chunkId })
    assertEquals(liveNote.title, result.hits.single().noteTitle)
    assertEquals(liveChunk.text, result.hits.single().text)
    assertEquals(5, result.examinedCandidates)
    assertEquals(listOf(listOf(11L, 12L, 13L, 14L, 15L)), chunkRepository.idRequests)
    assertEquals(listOf(listOf(1L, 2L, 3L, 999L)), noteRepository.idRequests)
  }

  @Test
  fun equalDistancesBreakTiesByChunkId() = runTest {
    val chunks = listOf(
      retrievalChunk(id = 22, noteId = 1),
      retrievalChunk(id = 21, noteId = 1),
      retrievalChunk(id = 23, noteId = 1),
    )
    val neighbors = listOf(
      EmbeddingNeighbor(3, 23, EMBEDDING_MODEL_ID, 0.5),
      EmbeddingNeighbor(1, 21, EMBEDDING_MODEL_ID, 0.5),
      EmbeddingNeighbor(2, 22, EMBEDDING_MODEL_ID, 0.5),
    )

    val result =
      retriever(
        embeddingRepository = FixedNeighborEmbeddingRepository(neighbors),
        chunkRepository = MapChunkRepository(chunks),
        noteRepository = MapNoteRepository(listOf(retrievalNote(id = 1))),
      ).search("question")

    assertEquals(listOf(21L, 22L, 23L), result.hits.map { hit -> hit.chunkId })
  }

  @Test
  fun anInvalidQueryVectorFailsBeforeStorageIsQueried() = runTest {
    val embeddingRepository = FixedNeighborEmbeddingRepository()

    val short =
      runCatching {
        retriever(
          embedder = RecordingTextEmbedder(FloatArray(EMBEDDING_DIMENSIONS - 1) { 0.5f }),
          embeddingRepository = embeddingRepository,
        ).search("question")
      }.exceptionOrNull()
    val nonFinite =
      runCatching {
        retriever(
          embedder = RecordingTextEmbedder(FloatArray(EMBEDDING_DIMENSIONS) { Float.NaN }),
          embeddingRepository = embeddingRepository,
        ).search("question")
      }.exceptionOrNull()

    assertTrue("expected EmbeddingUnavailableException, was $short", short is EmbeddingUnavailableException)
    assertTrue(
      "expected EmbeddingUnavailableException, was $nonFinite",
      nonFinite is EmbeddingUnavailableException,
    )
    assertTrue(embeddingRepository.requests.isEmpty())
  }

  @Test
  fun embedderUnavailabilityPropagatesUnchanged() = runTest {
    val embeddingRepository = FixedNeighborEmbeddingRepository()
    val failure = EmbeddingUnavailableException("embedding pack is not installed")

    val thrown =
      runCatching {
        retriever(
          embedder = RecordingTextEmbedder(failure = failure),
          embeddingRepository = embeddingRepository,
        ).search("question")
      }.exceptionOrNull()

    assertSame(failure, thrown)
    assertTrue(embeddingRepository.requests.isEmpty())
  }

  @Test
  fun cancellationIsRethrownNotConverted() = runTest {
    val embeddingRepository = FixedNeighborEmbeddingRepository()
    val cancellation = CancellationException("stop")

    val thrown =
      runCatching {
        retriever(
          embedder = RecordingTextEmbedder(failure = cancellation),
          embeddingRepository = embeddingRepository,
        ).search("question")
      }.exceptionOrNull()

    assertSame(cancellation, thrown)
    assertTrue(thrown is CancellationException)
    assertTrue(embeddingRepository.requests.isEmpty())
  }

  @Test
  fun limitsOutsideOneToTwentyAreRejectedBeforeEmbedding() = runTest {
    for (limit in listOf(0, -1, 21)) {
      val embedder = RecordingTextEmbedder()
      val embeddingRepository = FixedNeighborEmbeddingRepository()

      val thrown =
        runCatching {
          retriever(embedder = embedder, embeddingRepository = embeddingRepository)
            .search("question", limit = limit)
        }.exceptionOrNull()

      assertTrue("limit=$limit should be rejected, was $thrown", thrown is IllegalArgumentException)
      assertTrue(embedder.inputs.isEmpty())
      assertTrue(embeddingRepository.requests.isEmpty())
    }
  }

  private fun retriever(
    embedder: TextEmbedder = RecordingTextEmbedder(),
    embeddingRepository: EmbeddingRepository = FixedNeighborEmbeddingRepository(),
    chunkRepository: ChunkRepository = MapChunkRepository(),
    noteRepository: NoteRepository = MapNoteRepository(),
  ): EmbeddingSemanticRetriever =
    EmbeddingSemanticRetriever(
      textEmbedder = embedder,
      embeddingRepository = embeddingRepository,
      chunkRepository = chunkRepository,
      noteRepository = noteRepository,
    )
}
