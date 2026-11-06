package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Note

/**
 * CRUD surface for [Note]. Deletion has two phases: [softDelete] hides the note during the undo
 * window, and [purge] removes the row plus the index data that belongs to it.
 */
interface NoteRepository {
  suspend fun create(note: Note): Note

  suspend fun update(note: Note): Note

  suspend fun get(id: Long): Note?

  /** Active (not soft-deleted) notes, most recently updated first. */
  suspend fun listActive(): List<Note>

  suspend fun softDelete(id: Long, deletedAt: Long): Boolean

  suspend fun restore(id: Long): Boolean

  /**
   * Permanently removes the note and, atomically, its note-tag links, chunks and embeddings. AI
   * provenance is intentionally left untouched.
   */
  suspend fun purge(id: Long): Boolean
}
