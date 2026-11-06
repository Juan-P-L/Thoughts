package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.NoteTagEntity
import com.thoughts.app.domain.model.NoteTag

fun NoteTag.toEntity(): NoteTagEntity = NoteTagEntity(
  id = id,
  noteId = noteId,
  tagId = tagId,
  createdAt = createdAt,
)

fun NoteTagEntity.toDomain(): NoteTag = NoteTag(
  id = id,
  noteId = noteId,
  tagId = tagId,
  createdAt = createdAt,
)
