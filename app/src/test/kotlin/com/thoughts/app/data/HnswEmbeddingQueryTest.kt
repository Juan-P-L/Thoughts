package com.thoughts.app.data

import com.thoughts.app.ai.retrieval.cosineDistance
import com.thoughts.app.ai.retrieval.seededVector
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Proves the production HNSW query on a real temporary store.
 *
 * The fixture is small enough (24 vectors, default `neighborsPerNode = 30`) that approximate search
 * must agree with brute-force cosine. The expected ranking is computed from the vectors **read back
 * from the store**, so a serialization or index problem cannot hide behind the in-memory fixture.
 */
class HnswEmbeddingQueryTest : ObjectBoxTestBase() {

  @Test
  fun nearestNeighborsAgreeWithBruteForceCosine() = runTest {
    seedVectors(count = 24)
    val stored = storedVectors()
    assertEquals("Fixture rows must be read back from the store", 24, stored.size)

    val identicalChunkId = stored.entries.first { (_, vector) -> vector.all { it == 0.25f } }.key
    val queries =
      listOf(
        stored.getValue(identicalChunkId),
        seededVector(seed = 101),
        seededVector(seed = 202),
      )

    for ((queryIndex, queryVector) in queries.withIndex()) {
      val actual = embeddingRepository().nearestNeighbors(queryVector, K)
      val expected = bruteForceTopK(stored, queryVector, K)

      assertEquals("query=$queryIndex", expected, actual.map { neighbor -> neighbor.chunkId })
      assertEquals(
        "Distances must be non-decreasing for query=$queryIndex",
        actual.map { neighbor -> neighbor.distance }.sorted(),
        actual.map { neighbor -> neighbor.distance },
      )

      val repeated = embeddingRepository().nearestNeighbors(queryVector, K)
      assertEquals(
        "Repeated identical queries must be stable for query=$queryIndex",
        actual.map { neighbor -> neighbor.chunkId },
        repeated.map { neighbor -> neighbor.chunkId },
      )
      println(
        "hnsw_evidence fixture=${stored.size} k=$K query=$queryIndex " +
          "order=${actual.map { neighbor -> neighbor.chunkId }} " +
          "distances=${actual.map { neighbor -> "%.5f".format(neighbor.distance) }}",
      )
    }

    val identical = embeddingRepository().nearestNeighbors(queries.first(), K).first()
    assertEquals(identicalChunkId, identical.chunkId)
    assertTrue("Identical vector distance was ${identical.distance}", identical.distance < 1e-5)
    println(
      "hnsw_evidence identical_chunk=$identicalChunkId " +
        "distance=${"%.8f".format(identical.distance)}",
    )
  }

  @Test
  fun malformedQueriesAreRejectedBeforeObjectBoxAndTheStoreStaysUsable() = runTest {
    seedVectors(count = 3)
    val valid = seededVector(seed = 7)

    val wrongLength =
      runCatching {
        embeddingRepository().nearestNeighbors(FloatArray(EMBEDDING_DIMENSIONS - 1) { 0.5f }, 3)
      }.exceptionOrNull()
    val tooLong =
      runCatching {
        embeddingRepository().nearestNeighbors(FloatArray(EMBEDDING_DIMENSIONS + 1) { 0.5f }, 3)
      }.exceptionOrNull()
    val nonFinite =
      runCatching {
        embeddingRepository().nearestNeighbors(FloatArray(EMBEDDING_DIMENSIONS) { Float.NaN }, 3)
      }.exceptionOrNull()
    val zeroLimit =
      runCatching { embeddingRepository().nearestNeighbors(valid, 0) }.exceptionOrNull()

    assertTrue("wrong length was $wrongLength", wrongLength is IllegalArgumentException)
    assertTrue("too long was $tooLong", tooLong is IllegalArgumentException)
    assertTrue("non-finite was $nonFinite", nonFinite is IllegalArgumentException)
    assertTrue("zero limit was $zeroLimit", zeroLimit is IllegalArgumentException)

    assertEquals(1, embeddingRepository().nearestNeighbors(valid, 1).size)
  }

  @Test
  fun anEmptyIndexReturnsNoNeighbours() = runTest {
    val neighbors = embeddingRepository().nearestNeighbors(seededVector(seed = 5), 5)

    assertTrue(neighbors.isEmpty())
  }

  @Test
  fun foreignVectorsAreNeverReturnedEvenWhenTheyAreTheClosest() = runTest {
    val note = noteRepository().create(note())
    val chunks =
      chunkRepository().replaceForNote(
        note.id,
        (0 until 3).map { ordinal -> chunk(note.id, ordinal = ordinal) },
      )
    val query = seededVector(seed = 909)
    // The foreign row is an exact match but belongs to another model family.
    embeddingRepository().put(
      embedding(chunks[0].id, vector = query.copyOf(), modelId = "other-embedding-model"),
    )
    embeddingRepository().put(embedding(chunks[1].id, vector = seededVector(seed = 1_001)))
    embeddingRepository().put(embedding(chunks[2].id, vector = seededVector(seed = 1_002)))

    val neighbors = embeddingRepository().nearestNeighbors(query, 3)

    assertTrue(neighbors.isNotEmpty())
    assertTrue(neighbors.all { neighbor -> neighbor.modelId == EMBEDDING_MODEL_ID })
    assertFalse(neighbors.any { neighbor -> neighbor.chunkId == chunks[0].id })
  }

  @Test
  fun deletingAnEmbeddingRemovesItFromTheResults() = runTest {
    val seeded = seedVectors(count = 3)
    val query = seeded.vectors[1]
    val nearestBefore = embeddingRepository().nearestNeighbors(query, 3)
    val target = nearestBefore.first().chunkId

    embeddingRepository().deleteForChunk(target)

    val nearestAfter = embeddingRepository().nearestNeighbors(query, 3)
    assertFalse(nearestAfter.any { neighbor -> neighbor.chunkId == target })
    assertEquals(2, nearestAfter.size)
  }

  @Test
  fun theResultLimitIsHonoured() = runTest {
    seedVectors(count = 10)

    val neighbors = embeddingRepository().nearestNeighbors(seededVector(seed = 33), 3)

    assertEquals(3, neighbors.size)
  }

  @Test
  fun resultsSurviveAStoreReopen() = runTest {
    seedVectors(count = 6)
    val query = seededVector(seed = 55)
    val before = embeddingRepository().nearestNeighbors(query, 4)

    reopenStore()

    val after = embeddingRepository().nearestNeighbors(query, 4)
    assertEquals(before.map { neighbor -> neighbor.chunkId }, after.map { neighbor -> neighbor.chunkId })
    before.zip(after).forEach { (left, right) ->
      assertEquals(left.distance, right.distance, 1e-9)
    }
  }

  private suspend fun seedVectors(count: Int): SeededFixture {
    val note = noteRepository().create(note())
    val chunks =
      chunkRepository().replaceForNote(
        note.id,
        (0 until count).map { ordinal -> chunk(note.id, ordinal = ordinal, text = "chunk $ordinal") },
      )
    // The first vector is a plain constant so a test can locate its exact match; the rest are
    // distinct pseudo-random directions.
    val vectors =
      chunks.mapIndexed { index, stored ->
        val vector = if (index == 0) FloatArray(EMBEDDING_DIMENSIONS) { 0.25f } else seededVector(1_000L + index)
        embeddingRepository().put(embedding(stored.id, vector = vector))
        vector
      }
    return SeededFixture(chunkIds = chunks.map { stored -> stored.id }, vectors = vectors)
  }

  private fun storedVectors(): Map<Long, FloatArray> =
    store
      .boxFor(EmbeddingEntity::class.java)
      .query()
      .build()
      .use { query ->
        query.find().associate { entity -> entity.chunkId to entity.vector!!.copyOf() }
      }

  private fun bruteForceTopK(
    stored: Map<Long, FloatArray>,
    queryVector: FloatArray,
    k: Int,
  ): List<Long> =
    stored.entries
      .map { (chunkId, vector) -> chunkId to cosineDistance(queryVector, vector) }
      .sortedWith(compareBy({ (_, distance) -> distance }, { (chunkId, _) -> chunkId }))
      .take(k)
      .map { (chunkId, _) -> chunkId }

  private data class SeededFixture(val chunkIds: List<Long>, val vectors: List<FloatArray>)

  private companion object {
    const val K = 5
  }
}
