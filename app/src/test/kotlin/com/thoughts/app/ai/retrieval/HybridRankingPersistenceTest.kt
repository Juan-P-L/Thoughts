package com.thoughts.app.ai.retrieval

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.repository.ObjectBoxLexicalCorpusRepository
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.retrieval.CONTEXT_ESTIMATED_TOKEN_BUDGET
import com.thoughts.app.domain.retrieval.estimatedContextTokens
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Hybrid ranking over a real temporary ObjectBox store with the production retrievers.
 *
 * The semantic side runs the real HNSW query and the lexical side the real corpus snapshot; only the
 * embedder is scripted, so no model is loaded and nothing leaves the JVM. The vectors are controlled,
 * which is why the expected ranks are exact here: this proves mechanics, not live retrieval quality.
 */
class HybridRankingPersistenceTest : ObjectBoxTestBase() {

  @Test
  fun theEnglishQuestionRanksItsOwnNoteFirst() = runTest {
    val englishVector = seededVector(seed = 1_001)
    val english = seedNote("Launch plan", "The launch review is on Friday and needs two demos.", englishVector)
    seedNote(
      "Plan de lanzamiento",
      "La revisión del lanzamiento es el viernes y necesita dos demostraciones.",
      seededVector(seed = 2_002),
    )
    seedNote("Travel packing", "Pack a rain jacket and hiking boots for the trip.", seededVector(seed = 3_003))

    val result = retriever(RecordingTextEmbedder(englishVector)).search("When is the launch review?")

    val hit = result.hits.first()
    assertEquals(english.note.id, hit.noteId)
    assertEquals("Launch plan", hit.noteTitle)
    assertEquals(english.chunks.single().id, hit.chunkId)
    assertEquals("The launch review is on Friday and needs two demos.", hit.text)
    assertEquals(0, hit.ordinal)
    assertEquals(0, hit.startOffset)
    assertEquals(hit.text.length, hit.endOffset)
    // The only lexical hit is normalized to 1.0 and the identical query/document vector is distance 0.
    assertEquals(1.0, hit.lexicalScore!!, 1e-6)
    assertEquals(1.0, hit.semanticSimilarity!!, 1e-6)
    assertEquals(1.0, hit.score, 1e-6)
    assertTrue(result.semanticCandidateCount >= 1)
    assertTrue(result.lexicalCandidateCount >= 1)
  }

  @Test
  fun theSpanishQuestionRanksItsOwnNoteFirst() = runTest {
    seedNote("Launch plan", "The launch review is on Friday and needs two demos.", seededVector(seed = 11))
    val spanishVector = seededVector(seed = 22)
    val spanish =
      seedNote(
        "Plan de lanzamiento",
        "La revisión del lanzamiento es el viernes y necesita dos demostraciones.",
        spanishVector,
      )

    val result = retriever(RecordingTextEmbedder(spanishVector)).search("¿Cuándo es la revisión del lanzamiento?")

    val hit = result.hits.first()
    assertEquals(spanish.note.id, hit.noteId)
    assertEquals("Plan de lanzamiento", hit.noteTitle)
    assertEquals(spanish.chunks.single().id, hit.chunkId)
    assertTrue(hit.text.contains("viernes"))
  }

  @Test
  fun aChunkedNoteWithoutVectorsOnlySurvivesAsTheStrongestLexicalMatch() = runTest {
    val strongest = seedNote("Quasar plan", "quasar atlas alpha", state = IndexState.CHUNKED)
    seedNote("Quasar followup", "quasar beta", state = IndexState.CHUNKED)

    val result = retriever(RecordingTextEmbedder()).search("quasar atlas")

    // Nothing in the store has a vector yet, so only the lexical pool contributes.
    assertEquals(0, result.semanticCandidateCount)
    assertEquals(2, result.lexicalCandidateCount)
    // The strongest lexical match reaches exactly the lexical weight: no renormalization, no vector.
    val lexicalOnly = result.hits.single()
    assertEquals(strongest.note.id, lexicalOnly.noteId)
    assertEquals(1.0, lexicalOnly.lexicalScore!!, 1e-6)
    assertNull(lexicalOnly.semanticSimilarity)
    assertEquals(0.4, lexicalOnly.score, 1e-6)
    // The weaker CHUNKED note cannot clear the floor.
    assertEquals(listOf(strongest.note.id), result.hits.map { hit -> hit.noteId })
  }

  @Test
  fun atMostThreeChunksOfOneNoteReachTheContext() = runTest {
    val vector = seededVector(seed = 5)
    val seed =
      seedNote(
        "Atlas log",
        listOf("atlas alpha", "atlas bravo", "atlas charlie", "atlas delta", "atlas echo"),
        List(5) { vector.copyOf() },
      )
    assertEquals(5, seed.chunks.size)

    val result = retriever(RecordingTextEmbedder(vector)).search("atlas", limit = 6)

    assertEquals(3, result.hits.size)
    assertEquals(setOf(seed.note.id), result.hits.map { hit -> hit.noteId }.toSet())
    assertEquals(3, result.hits.map { hit -> hit.chunkId }.distinct().size)
  }

  @Test
  fun theContextStaysInsideTheTokenBudgetEvenBelowTheLimit() = runTest {
    // Every note is an equally strong lexical hit with an equally sized chunk, so only the budget can
    // cap the context: 16 + ceil(7 / 4) + ceil(654 / 4) = 182 estimated tokens per chunk.
    val body = "atlas " + "lorem ipsum ".repeat(54)
    assertEquals(182, estimatedContextTokens("Atlas 0", body))
    val notes =
      (0 until 8).map { index -> seedNote("Atlas $index", body, seededVector(seed = 200L + index)) }

    val result = retriever(RecordingTextEmbedder(seededVector(seed = 999))).search("atlas", limit = 8)

    assertEquals(7, result.hits.size)
    assertEquals(8, notes.map { seeded -> seeded.note.id }.toSet().size)
    assertTrue(result.hits.size <= 8)
    assertEquals(
      result.hits.size,
      result.hits.map { hit -> hit.noteId }.distinct().size,
    )
    val spent = result.hits.sumOf { hit -> estimatedContextTokens(hit.noteTitle, hit.text) }
    assertTrue("spent $spent of $CONTEXT_ESTIMATED_TOKEN_BUDGET", spent <= CONTEXT_ESTIMATED_TOKEN_BUDGET)
  }

  @Test
  fun rankingWritesNoNotesChunksOrEmbeddings() = runTest {
    val vector = seededVector(seed = 42)
    val seeded = seedNote("Launch plan", "The launch review is on Friday and needs two demos.", vector)
    val notesBefore = store.boxFor(NoteEntity::class.java).count()
    val chunksBefore = store.boxFor(ChunkEntity::class.java).count()
    val embeddingsBefore = store.boxFor(EmbeddingEntity::class.java).count()
    val noteBefore = noteRepository().get(seeded.note.id)!!

    retriever(RecordingTextEmbedder(vector)).search("When is the launch review?")

    assertEquals(notesBefore, store.boxFor(NoteEntity::class.java).count())
    assertEquals(chunksBefore, store.boxFor(ChunkEntity::class.java).count())
    assertEquals(embeddingsBefore, store.boxFor(EmbeddingEntity::class.java).count())
    assertEquals(noteBefore, noteRepository().get(seeded.note.id))
  }

  @Test
  fun anEmptyStoreReturnsNoContextFromTheProductionGraph() = runTest {
    val embedder = RecordingTextEmbedder()

    val result = retriever(embedder).search("anything at all")

    assertTrue(result.hits.isEmpty())
    assertEquals(0, result.lexicalCandidateCount)
    assertEquals(0, result.semanticCandidateCount)
    // Fusion adds no second pass: the question is embedded exactly once.
    assertEquals(1, embedder.inputs.size)
  }

  private fun retriever(embedder: TextEmbedder) =
    WeightedHybridRetriever(
      lexicalRetriever =
        ChunkLexicalRetriever(
          ObjectBoxLexicalCorpusRepository(store, dispatcher),
          indexManifestRepository(),
          dispatcher,
        ),
      semanticRetriever =
        EmbeddingSemanticRetriever(
          textEmbedder = embedder,
          embeddingRepository = embeddingRepository(),
          chunkRepository = chunkRepository(),
          noteRepository = noteRepository(),
        ),
    )

  private suspend fun seedNote(
    title: String,
    text: String,
    vector: FloatArray? = null,
    state: IndexState = IndexState.INDEXED,
  ): SeededNote = seedNote(title, listOf(text), vector?.let { listOf(it) } ?: emptyList(), state)

  /**
   * Writes one note whose chunks are exact substrings of its body, then the given vectors. Offsets and
   * hashes are real, so the production lexical snapshot accepts every chunk.
   */
  private suspend fun seedNote(
    title: String,
    chunkTexts: List<String>,
    vectors: List<FloatArray>,
    state: IndexState = IndexState.INDEXED,
  ): SeededNote {
    check(vectors.isEmpty() || vectors.size == chunkTexts.size)
    val body = chunkTexts.joinToString("\n\n")
    val note = noteRepository().create(note(title = title, bodyMarkdown = body, indexState = state))
    var cursor = 0
    val drafts =
      chunkTexts.mapIndexed { ordinal, text ->
        val start = body.indexOf(text, cursor)
        check(start >= 0) { "Chunk $ordinal must be an exact substring of the body" }
        cursor = start + text.length
        Chunk(
          noteId = note.id,
          ordinal = ordinal,
          text = text,
          startOffset = start,
          endOffset = start + text.length,
          contentHash = lexicalHash(text),
          indexVersion = CURRENT_CHUNK_VERSION,
        )
      }
    val chunks = chunkRepository().replaceForNote(note.id, drafts)
    chunks.forEachIndexed { index, chunk ->
      vectors.getOrNull(index)?.let { vector ->
        embeddingRepository().put(embedding(chunk.id, vector = vector))
      }
    }
    return SeededNote(note = note, chunks = chunks)
  }

  private data class SeededNote(val note: Note, val chunks: List<Chunk>)
}
