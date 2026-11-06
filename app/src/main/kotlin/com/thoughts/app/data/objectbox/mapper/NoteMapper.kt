package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin

fun Note.toEntity(): NoteEntity = NoteEntity(
  id = id,
  title = title,
  bodyMarkdown = bodyMarkdown,
  origin = origin.name,
  createdAt = createdAt,
  updatedAt = updatedAt,
  deletedAt = deletedAt,
  indexState = indexState.name,
  aiResultId = aiResultId,
)

fun NoteEntity.toDomain(): Note = Note(
  id = id,
  title = title,
  bodyMarkdown = bodyMarkdown,
  origin = NoteOrigin.valueOf(origin),
  createdAt = createdAt,
  updatedAt = updatedAt,
  deletedAt = deletedAt,
  indexState = IndexState.valueOf(indexState),
  aiResultId = aiResultId,
)
