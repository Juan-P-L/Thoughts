package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag

/**
 * Explicit note-tag join. Implementations must never create duplicate `(noteId, tagId)` rows.
 */
interface NoteTagRepository {
  suspend fun add(noteId: Long, tagId: Long, createdAt: Long): NoteTag

  suspend fun remove(noteId: Long, tagId: Long): Boolean

  suspend fun tagsForNote(noteId: Long): List<Tag>

  suspend fun noteIdsForTag(tagId: Long): List<Long>

  suspend fun deleteForNote(noteId: Long)
}
