package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.domain.model.Embedding

/** EmbeddingGemma 300M dimensions, and the dimension of the HNSW index. */
const val EMBEDDING_DIMENSIONS = 768

/**
 * Validates the embedding invariant before the row reaches ObjectBox. A vector must be present and
 * contain exactly [EMBEDDING_DIMENSIONS] floats.
 */
fun Embedding.toEntity(): EmbeddingEntity {
  require(dimensions == EMBEDDING_DIMENSIONS) {
    "Embedding dimensions must be $EMBEDDING_DIMENSIONS, was $dimensions"
  }
  require(vector.size == dimensions) {
    "Embedding vector must contain $dimensions floats, had ${vector.size}"
  }
  return EmbeddingEntity(
    id = id,
    chunkId = chunkId,
    modelId = modelId,
    dimensions = dimensions,
    vector = vector.copyOf(),
    createdAt = createdAt,
  )
}

fun EmbeddingEntity.toDomain(): Embedding {
  val resolvedVector = requireNotNull(vector) { "Embedding vector must not be null" }
  require(dimensions == EMBEDDING_DIMENSIONS) {
    "Embedding dimensions must be $EMBEDDING_DIMENSIONS, was $dimensions"
  }
  require(resolvedVector.size == dimensions) {
    "Embedding vector must contain $dimensions floats, had ${resolvedVector.size}"
  }
  return Embedding(
    id = id,
    chunkId = chunkId,
    modelId = modelId,
    dimensions = dimensions,
    vector = resolvedVector.copyOf(),
    createdAt = createdAt,
  )
}
