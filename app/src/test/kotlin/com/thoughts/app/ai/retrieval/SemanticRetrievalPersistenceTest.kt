package com.thoughts.app.ai.retrieval

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.model.IndexState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end retrieval over a real temporary ObjectBox store with a scripted embedder.
 *
 * These cases prove the plumbing the fake-based suite cannot: the HNSW query result is joined with
 * the persisted chunk and note rows, `INDEXED`-only filtering survives real soft-delete/stale state,
 * and hits carry the note's current title plus the chunk's stored offsets. The embedder is a fake,
 * so no model is loaded and nothing leaves the JVM.
 */
class SemanticRetrievalPersistenceTest : ObjectBoxTestBase() {

  @Test
  fun hitsCarryTheCurrentNoteTitleAndStoredChunkFields() = runTest {
    val note = noteRepository().create(note(title = "Launch plan", indexState = IndexState.INDEXED))
    val chunks =
      chunkRepository().replaceForNote(
        note.id,
        listOf(
          chunk(note.id, ordinal = 0, text = "Draft the launch checklist"),
          chunk(note.id, ordinal = 1, text = "Book the venue for the launch"),
        ),
      )
    val target = chunks[1]
    val query = seededVector(seed = 42)
    embeddingRepository().put(embedding(target.id, vector = query.copyOf()))
    embeddingRepository().put(embedding(chunks[0].id, vector = seededVector(seed = 43)))

    // The hit must report the note's current title, not a copy captured when the vector was written.
    noteRepository().update(note.copy(title = "Launch plan (revised)"))

    val result = retriever(RecordingTextEmbedder(query)).search("when is the launch?", limit = 2)

    val hit = result.hits.first()
    assertEquals(target.id, hit.chunkId)
    assertEquals(note.id, hit.noteId)
    assertEquals("Launch plan (revised)", hit.noteTitle)
    assertEquals(target.ordinal, hit.ordinal)
    assertEquals(target.text, hit.text)
    assertEquals(target.startOffset, hit.startOffset)
    assertEquals(target.endOffset, hit.endOffset)
    assertEquals(0.0, hit.distance, 1e-5)
    assertEquals(2, result.examinedCandidates)
    assertFalse(result.candidateLimitReached)
  }

  @Test
  fun deletedStaleMissingAndOrphanSourcesAreDropped() = runTest {
    val live = noteRepository().create(note(title = "Live", indexState = IndexState.INDEXED))
    val stale = noteRepository().create(note(title = "Stale", indexState = IndexState.INDEXED))
    val deleted = noteRepository().create(note(title = "Deleted", indexState = IndexState.INDEXED))
    val orphan = noteRepository().create(note(title = "Orphan", indexState = IndexState.INDEXED))

    val liveChunks =
      chunkRepository().replaceForNote(
        live.id,
        listOf(
          chunk(live.id, ordinal = 0, text = "kept chunk"),
          chunk(live.id, ordinal = 1, text = "chunk row removed"),
        ),
      )
    val staleChunk =
      chunkRepository().replaceForNote(stale.id, listOf(chunk(stale.id, text = "stale chunk"))).single()
    val deletedChunk =
      chunkRepository()
        .replaceForNote(deleted.id, listOf(chunk(deleted.id, text = "deleted chunk")))
        .single()
    val orphanChunk =
      chunkRepository().replaceForNote(orphan.id, listOf(chunk(orphan.id, text = "orphan chunk"))).single()

    val query = seededVector(seed = 7)
    embeddingRepository().put(embedding(liveChunks[0].id, vector = query.copyOf()))
    embeddingRepository().put(embedding(liveChunks[1].id, vector = seededVector(seed = 8)))
    embeddingRepository().put(embedding(staleChunk.id, vector = seededVector(seed = 9)))
    embeddingRepository().put(embedding(deletedChunk.id, vector = seededVector(seed = 10)))
    embeddingRepository().put(embedding(orphanChunk.id, vector = seededVector(seed = 11)))

    // Superseded body: chunks no longer match the note, so the note is not INDEXED any more.
    noteRepository().setIndexStateIfBodyUnchanged(stale.id, "Some body", IndexState.STALE)
    noteRepository().softDelete(deleted.id, deletedAt = 5_000)
    // The chunk row and the note row disappear behind the embedding row's back, as a partial write
    // or an out-of-band cleanup could leave them.
    store.boxFor(ChunkEntity::class.java).remove(liveChunks[1].id)
    store.boxFor(NoteEntity::class.java).remove(orphan.id)

    val result = retriever(RecordingTextEmbedder(query)).search("question", limit = 3)

    assertEquals(listOf(liveChunks[0].id), result.hits.map { hit -> hit.chunkId })
    assertEquals("Live", result.hits.single().noteTitle)
    assertEquals("kept chunk", result.hits.single().text)
    assertEquals(5, result.examinedCandidates)
    assertFalse(result.candidateLimitReached)
  }

  @Test
  fun anEmptyStoreReturnsNoHitsFromTheProductionGraph() = runTest {
    val embedder = RecordingTextEmbedder()

    val result = retriever(embedder).search("anything at all")

    assertTrue(result.hits.isEmpty())
    assertEquals(0, result.examinedCandidates)
    assertFalse(result.candidateLimitReached)
    assertEquals(
      listOf(EmbeddingInput(role = EmbeddingRole.QUERY, title = null, text = "anything at all")),
      embedder.inputs,
    )
  }

  @Test
  fun theBudgetIsConsumedAndTheLimitCapsTheHits() = runTest {
    val note = noteRepository().create(note(title = "Long note", indexState = IndexState.INDEXED))
    val chunks =
      chunkRepository().replaceForNote(
        note.id,
        (0 until 14).map { ordinal -> chunk(note.id, ordinal = ordinal, text = "chunk $ordinal") },
      )
    chunks.forEachIndexed { index, stored ->
      embeddingRepository().put(embedding(stored.id, vector = seededVector(seed = 500L + index)))
    }
    val embeddingsBefore = store.boxFor(EmbeddingEntity::class.java).count()

    // limit = 3 asks storage for 12 neighbours, even though 14 rows exist.
    val result = retriever(RecordingTextEmbedder(seededVector(seed = 501))).search("question", limit = 3)

    assertEquals(3, result.hits.size)
    assertEquals(12, result.examinedCandidates)
    assertTrue(result.candidateLimitReached)
    assertEquals(
      "Retrieval must not write embeddings",
      embeddingsBefore,
      store.boxFor(EmbeddingEntity::class.java).count(),
    )
  }

  @Test
  fun questionsInBothLanguagesReachTheIndexAndReturnTheirOwnSource() = runTest {
    val english = noteRepository().create(note(title = "Launch plan", indexState = IndexState.INDEXED))
    val spanish = noteRepository().create(note(title = "Receta de sopa", indexState = IndexState.INDEXED))
    val englishChunk =
      chunkRepository()
        .replaceForNote(english.id, listOf(chunk(english.id, text = "The launch is on Friday")))
        .single()
    val spanishChunk =
      chunkRepository()
        .replaceForNote(spanish.id, listOf(chunk(spanish.id, text = "Cocinar la sopa a fuego lento")))
        .single()
    val englishVector = seededVector(seed = 1_001)
    val spanishVector = seededVector(seed = 2_002)
    embeddingRepository().put(embedding(englishChunk.id, vector = englishVector.copyOf()))
    embeddingRepository().put(embedding(spanishChunk.id, vector = spanishVector.copyOf()))

    val englishResult =
      retriever(RecordingTextEmbedder(englishVector)).search("When is the launch?", limit = 1)
    val spanishResult =
      retriever(RecordingTextEmbedder(spanishVector)).search("¿Cómo cocino la sopa?", limit = 1)

    assertEquals(englishChunk.id, englishResult.hits.single().chunkId)
    assertEquals("Launch plan", englishResult.hits.single().noteTitle)
    assertEquals(spanishChunk.id, spanishResult.hits.single().chunkId)
    assertEquals("Receta de sopa", spanishResult.hits.single().noteTitle)
  }

  @Test
  fun idSetReadsAreExactAndSkipTheQueryForNoIds() = runTest {
    val first = noteRepository().create(note(title = "First", indexState = IndexState.INDEXED))
    val second = noteRepository().create(note(title = "Second", indexState = IndexState.INDEXED))
    val firstChunk = chunkRepository().replaceForNote(first.id, listOf(chunk(first.id))).single()
    val secondChunk = chunkRepository().replaceForNote(second.id, listOf(chunk(second.id))).single()

    assertTrue(chunkRepository().getByIds(emptyList()).isEmpty())
    assertTrue(noteRepository().getByIds(emptyList()).isEmpty())
    assertTrue(chunkRepository().getByIds(listOf(firstChunk.id + 500)).isEmpty())
    assertEquals(
      listOf(firstChunk.id),
      chunkRepository().getByIds(listOf(firstChunk.id, firstChunk.id + 500)).map { stored -> stored.id },
    )
    assertEquals(
      listOf(second.id),
      noteRepository().getByIds(listOf(second.id, first.id + 500)).map { stored -> stored.id },
    )
    assertEquals(
      setOf(firstChunk.id, secondChunk.id),
      chunkRepository().getByIds(listOf(firstChunk.id, secondChunk.id)).map { stored -> stored.id }.toSet(),
    )
  }

  private fun retriever(embedder: RecordingTextEmbedder) =
    EmbeddingSemanticRetriever(
      textEmbedder = embedder,
      embeddingRepository = embeddingRepository(),
      chunkRepository = chunkRepository(),
      noteRepository = noteRepository(),
    )
}
