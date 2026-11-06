package com.thoughts.app.domain.model

/**
 * The vector representation of a [Chunk] for a specific embedding model.
 *
 * [dimensions] is 768 for EmbeddingGemma 300M in the MVP and must match [vector] size. Vectors are
 * stored as float arrays in ObjectBox so HNSW can index them.
 */
data class Embedding(
  val id: Long = 0,
  val chunkId: Long,
  val modelId: String,
  val dimensions: Int,
  val vector: FloatArray,
  val createdAt: Long,
)
