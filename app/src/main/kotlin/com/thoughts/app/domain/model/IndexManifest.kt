package com.thoughts.app.domain.model

/**
 * Metadata about the current retrieval index. There is exactly one manifest per database; versions
 * are bumped whenever chunking, lexical scoring, or the HNSW index changes.
 */
data class IndexManifest(
  val embeddingModelId: String,
  val chunkingVersion: Int,
  val lexicalScorerVersion: Int,
  val hnswIndexVersion: Int,
  val lastFullIndexAt: Long? = null,
  val lastIndexedNoteAt: Long? = null,
)
