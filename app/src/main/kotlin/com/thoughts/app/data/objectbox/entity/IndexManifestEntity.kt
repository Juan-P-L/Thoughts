package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id

/**
 * The single index manifest row. The domain model intentionally has no id; the repository reuses
 * this row on every upsert.
 */
@Entity
data class IndexManifestEntity(
  @Id var id: Long = 0,
  var embeddingModelId: String = "",
  var chunkingVersion: Int = 0,
  var lexicalScorerVersion: Int = 0,
  var hnswIndexVersion: Int = 0,
  var lastFullIndexAt: Long? = null,
  var lastIndexedNoteAt: Long? = null,
)
