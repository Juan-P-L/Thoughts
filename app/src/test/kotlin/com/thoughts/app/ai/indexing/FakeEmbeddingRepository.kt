package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.retrieval.EmbeddingNeighbor
import kotlin.math.sqrt

/** In-memory [EmbeddingRepository] that records every write and enforces the production invariants. */
class FakeEmbeddingRepository : EmbeddingRepository {
  val puts = mutableListOf<Embedding>()
  val neighborRequests = mutableListOf<NeighborRequest>()

  var failPut: Boolean = false

  override suspend fun put(embedding: Embedding): Embedding {
    if (failPut) throw IllegalStateException("embedding write failed")
    require(embedding.dimensions == EMBEDDING_DIMENSIONS) {
      "Embedding dimensions must be $EMBEDDING_DIMENSIONS, was ${embedding.dimensions}"
    }
    require(embedding.vector.size == embedding.dimensions) {
      "Embedding vector must contain ${embedding.dimensions} floats, had ${embedding.vector.size}"
    }
    puts.removeAll { it.chunkId == embedding.chunkId && it.modelId == embedding.modelId }
    puts.add(embedding)
    return embedding
  }

  override suspend fun getByChunkAndModel(chunkId: Long, modelId: String): Embedding? =
    puts.firstOrNull { it.chunkId == chunkId && it.modelId == modelId }

  override suspend fun deleteForChunk(chunkId: Long) {
    puts.removeAll { it.chunkId == chunkId }
  }

  override suspend fun deleteForModel(modelId: String) {
    puts.removeAll { it.modelId == modelId }
  }

  /** Brute-force stand-in for the HNSW query: cosine distance over the recorded rows. */
  override suspend fun nearestNeighbors(
    queryVector: FloatArray,
    maxResults: Int,
  ): List<EmbeddingNeighbor> {
    neighborRequests.add(NeighborRequest(queryVector.copyOf(), maxResults))
    if (maxResults <= 0) throw IllegalArgumentException("maxResults must be positive")
    if (queryVector.size != EMBEDDING_DIMENSIONS) {
      throw IllegalArgumentException("Query vector must contain $EMBEDDING_DIMENSIONS floats")
    }
    return puts.asSequence()
      .filter { it.modelId == EMBEDDING_MODEL_ID }
      .map { embedding ->
        EmbeddingNeighbor(
          embeddingId = embedding.id,
          chunkId = embedding.chunkId,
          modelId = embedding.modelId,
          distance = cosineDistance(queryVector, embedding.vector),
        )
      }
      .sortedWith(compareBy({ it.distance }, { it.chunkId }))
      .take(maxResults)
      .toList()
  }

  data class NeighborRequest(val queryVector: FloatArray, val maxResults: Int)

  private companion object {
    fun cosineDistance(left: FloatArray, right: FloatArray): Double {
      var dot = 0.0
      var leftNorm = 0.0
      var rightNorm = 0.0
      for (index in left.indices) {
        dot += left[index].toDouble() * right[index].toDouble()
        leftNorm += left[index].toDouble() * left[index].toDouble()
        rightNorm += right[index].toDouble() * right[index].toDouble()
      }
      val denominator = sqrt(leftNorm) * sqrt(rightNorm)
      return if (denominator == 0.0) 1.0 else 1.0 - dot / denominator
    }
  }
}
