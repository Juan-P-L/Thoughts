package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import kotlinx.coroutines.flow.Flow

/**
 * CRUD surface for [Note]. Deletion has two phases: [softDelete] hides the note during the undo
 * window, and [purge] removes the row plus the index data that belongs to it.
 */
interface NoteRepository {
  /** Notifies active-note observers after a transactional write performed by a sibling repository. */
  fun notifyExternalWrite() {}

  suspend fun create(note: Note): Note

  suspend fun update(note: Note): Note

  suspend fun get(id: Long): Note?

  /**
   * Notes whose ids are in [ids], in no particular order.
   *
   * Rows are returned regardless of [Note.deletedAt], so a caller can distinguish a missing note
   * from a soft-deleted one. An empty [ids] returns an empty list without querying storage.
   */
  suspend fun getByIds(ids: List<Long>): List<Note>

  /**
   * Atomically sets [indexState] only while the active note's body still equals
   * [expectedBodyMarkdown].
   *
   * Used by indexing so a pass never overwrites a newer editor save: a concurrent save changes the
   * body, so the compare-and-set fails and the editor's `STALE` state wins. The write never changes
   * the body, title or [Note.updatedAt]. Returns the updated note, or `null` when the note is
   * missing, soft-deleted, or the body changed.
   */
  suspend fun setIndexStateIfBodyUnchanged(
    id: Long,
    expectedBodyMarkdown: String,
    indexState: IndexState,
  ): Note?

  /** Active (not soft-deleted) notes, most recently updated first. */
  suspend fun listActive(): List<Note>

  /**
   * Emits the active note list after every completed write that may change it. The first emission
   * happens as soon as collection starts, so it doubles as the initial load.
   */
  fun observeActive(): Flow<List<Note>>

  suspend fun softDelete(id: Long, deletedAt: Long): Boolean

  suspend fun restore(id: Long): Boolean

  /**
   * Permanently removes the note and, atomically, its note-tag links, chunks and embeddings. AI
   * provenance is intentionally left untouched.
   */
  suspend fun purge(id: Long): Boolean

  /**
   * Permanently removes every note whose soft-delete marker is older than [cutoffMillis] and returns
   * how many rows were purged. Passing [Long.MAX_VALUE] finalizes deletes left by a previous process.
   */
  suspend fun purgeDeletedBefore(cutoffMillis: Long): Int
}
