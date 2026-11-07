package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.AiSourceEntity
import com.thoughts.app.domain.model.AiSource

fun AiSource.toEntity(): AiSourceEntity = AiSourceEntity(
  id = id,
  resultId = resultId,
  noteId = noteId,
  chunkId = chunkId,
  rank = rank,
  excerpt = excerpt,
  noteTitleSnapshot = noteTitleSnapshot,
)

fun AiSourceEntity.toDomain(): AiSource = AiSource(
  id = id,
  resultId = resultId,
  noteId = noteId,
  chunkId = chunkId,
  rank = rank,
  excerpt = excerpt,
  noteTitleSnapshot = noteTitleSnapshot,
)
