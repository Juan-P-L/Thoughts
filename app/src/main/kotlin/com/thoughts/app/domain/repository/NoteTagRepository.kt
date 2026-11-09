package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import kotlinx.coroutines.flow.Flow

/**
 * Explicit note-tag join. Implementations must never create duplicate `(noteId, tagId)` rows.
 */
interface NoteTagRepository {
  /** Notifies link observers after a transactional write performed by a sibling repository. */
  fun notifyExternalWrite() {}

  suspend fun add(noteId: Long, tagId: Long, createdAt: Long): NoteTag

  suspend fun remove(noteId: Long, tagId: Long): Boolean

  suspend fun tagsForNote(noteId: Long): List<Tag>

  suspend fun noteIdsForTag(tagId: Long): List<Long>

  suspend fun deleteForNote(noteId: Long)

  /**
   * Emits every note-tag link ordered by note id, then tag id. The first emission happens as soon as
   * collection starts, then after every write that actually changes the link rows.
   */
  fun observeAll(): Flow<List<NoteTag>>
}
