package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.retrieval.EmbeddingNeighbor

/**
 * Storage for chunk embeddings. There is at most one embedding per `(chunkId, modelId)` pair.
 *
 * Writes are validated; [nearestNeighbors] queries the persisted HNSW index.
 */
interface EmbeddingRepository {
  suspend fun put(embedding: Embedding): Embedding

  suspend fun getByChunkAndModel(chunkId: Long, modelId: String): Embedding?

  suspend fun deleteForChunk(chunkId: Long)

  suspend fun deleteForModel(modelId: String)

  /**
   * The stored embeddings nearest to [queryVector] by cosine distance, nearest first.
   *
   * Only rows whose model family equals
   * [com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID] are returned. The result is bounded by
   * [maxResults] and ordered by `(distance, chunkId)` so repeated identical queries are stable.
   *
   * [queryVector] must contain exactly
   * [com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS] finite floats and [maxResults] must be
   * positive; otherwise this throws [IllegalArgumentException] before ObjectBox is touched.
   */
  suspend fun nearestNeighbors(queryVector: FloatArray, maxResults: Int): List<EmbeddingNeighbor>
}
