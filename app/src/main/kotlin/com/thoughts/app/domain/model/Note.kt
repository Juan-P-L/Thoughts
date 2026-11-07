package com.thoughts.app.domain.model

/** How a note came to exist. */
enum class NoteOrigin {
  USER,
  AI,
}

/** Lifecycle of a note's retrieval index. */
enum class IndexState {
  NOT_INDEXED,
  INDEXING,
  INDEXED,
  STALE,
  FAILED,
}

/**
 * The user's primary content unit.
 *
 * Timestamps are UTC epoch milliseconds. [deletedAt] implements the soft-delete undo window; a
 * purged note is removed from the database entirely.
 */
data class Note(
  val id: Long = 0,
  val title: String,
  val bodyMarkdown: String,
  val origin: NoteOrigin,
  val createdAt: Long,
  val updatedAt: Long,
  val deletedAt: Long? = null,
  val indexState: IndexState,
  val aiResultId: Long? = null,
)
