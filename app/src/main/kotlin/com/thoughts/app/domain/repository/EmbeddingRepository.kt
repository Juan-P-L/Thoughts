package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Embedding

/**
 * Storage for chunk embeddings. There is at most one embedding per `(chunkId, modelId)` pair.
 *
 * This slice persists and validates vectors only; nearest-neighbor querying is a later feature.
 */
interface EmbeddingRepository {
  suspend fun put(embedding: Embedding): Embedding

  suspend fun getByChunkAndModel(chunkId: Long, modelId: String): Embedding?

  suspend fun deleteForChunk(chunkId: Long)

  suspend fun deleteForModel(modelId: String)
}
