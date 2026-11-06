package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.IndexManifestEntity
import com.thoughts.app.domain.model.IndexManifest

fun IndexManifest.toEntity(): IndexManifestEntity = IndexManifestEntity(
  embeddingModelId = embeddingModelId,
  chunkingVersion = chunkingVersion,
  lexicalScorerVersion = lexicalScorerVersion,
  hnswIndexVersion = hnswIndexVersion,
  lastFullIndexAt = lastFullIndexAt,
  lastIndexedNoteAt = lastIndexedNoteAt,
)

fun IndexManifestEntity.toDomain(): IndexManifest = IndexManifest(
  embeddingModelId = embeddingModelId,
  chunkingVersion = chunkingVersion,
  lexicalScorerVersion = lexicalScorerVersion,
  hnswIndexVersion = hnswIndexVersion,
  lastFullIndexAt = lastFullIndexAt,
  lastIndexedNoteAt = lastIndexedNoteAt,
)
