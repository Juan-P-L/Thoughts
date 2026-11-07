package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.AiResultEntity
import com.thoughts.app.domain.model.AiResult

fun AiResult.toEntity(): AiResultEntity = AiResultEntity(
  id = id,
  jobId = jobId,
  contentMarkdown = contentMarkdown,
  createdAt = createdAt,
  savedNoteId = savedNoteId,
  completedAt = completedAt,
)

fun AiResultEntity.toDomain(): AiResult = AiResult(
  id = id,
  jobId = jobId,
  contentMarkdown = contentMarkdown,
  createdAt = createdAt,
  savedNoteId = savedNoteId,
  completedAt = completedAt,
)
