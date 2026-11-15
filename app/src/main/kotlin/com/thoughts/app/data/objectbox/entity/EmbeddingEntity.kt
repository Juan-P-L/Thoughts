package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.HnswIndex
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index
import io.objectbox.annotation.VectorDistanceType

/**
 * A 768-dimension EmbeddingGemma vector. The HNSW index is declared here so ObjectBox maintains it
 * from the first insert; `EmbeddingRepository.nearestNeighbors` queries it with cosine distance.
 */
@Entity
data class EmbeddingEntity(
  @Id var id: Long = 0,
  @Index var chunkId: Long = 0,
  @Index var modelId: String = "",
  var dimensions: Int = 768,
  @HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE)
  var vector: FloatArray? = null,
  var createdAt: Long = 0,
)
