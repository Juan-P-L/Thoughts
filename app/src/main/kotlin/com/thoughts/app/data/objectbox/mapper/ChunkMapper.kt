package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.domain.model.Chunk

fun Chunk.toEntity(): ChunkEntity = ChunkEntity(
  id = id,
  noteId = noteId,
  ordinal = ordinal,
  text = text,
  startOffset = startOffset,
  endOffset = endOffset,
  contentHash = contentHash,
  indexVersion = indexVersion,
)

fun ChunkEntity.toDomain(): Chunk = Chunk(
  id = id,
  noteId = noteId,
  ordinal = ordinal,
  text = text,
  startOffset = startOffset,
  endOffset = endOffset,
  contentHash = contentHash,
  indexVersion = indexVersion,
)
