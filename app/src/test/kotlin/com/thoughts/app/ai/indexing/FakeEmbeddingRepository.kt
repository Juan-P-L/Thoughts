package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.repository.EmbeddingRepository

/** In-memory [EmbeddingRepository] that records every write and enforces the production invariants. */
class FakeEmbeddingRepository : EmbeddingRepository {
  val puts = mutableListOf<Embedding>()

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
}
