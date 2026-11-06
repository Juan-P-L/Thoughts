package com.thoughts.app.domain.model

/**
 * Explicit join between a note and a tag. A note can have many tags and a tag can be used by many
 * notes.
 */
data class NoteTag(
  val id: Long = 0,
  val noteId: Long,
  val tagId: Long,
  val createdAt: Long,
)
