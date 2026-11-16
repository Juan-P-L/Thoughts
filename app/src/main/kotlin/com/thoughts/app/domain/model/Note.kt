package com.thoughts.app.domain.model

/** How a note came to exist. */
enum class NoteOrigin {
  USER,
  AI,
}

/**
 * Lifecycle of a note's retrieval index.
 *
 * [NOT_INDEXED] means there are no current chunks (blank body, new note or import). [STALE] means
 * the content changed and the stored chunks may be old. [INDEXING] means an indexing pass is in
 * progress. [CHUNKED] means chunks, offsets, hashes and the chunking version are current, but
 * embeddings are not built yet. [INDEXED] means chunks and embeddings are current; only the
 * embedding pipeline may write it. Both states permit model-free lexical retrieval, which computes
 * transient metadata on demand. The manifest's `lexicalScorerVersion` records successful algorithm
 * processing, not persisted statistics or full-library coverage. [FAILED] means the last indexing
 * attempt failed.
 */
enum class IndexState {
  NOT_INDEXED,
  INDEXING,
  CHUNKED,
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
