package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Chunk

/**
 * Storage for retrieval chunks. [replaceForNote] is the atomic write path used by indexing: old
 * chunks and their embeddings are deleted before the replacement set is written.
 */
interface ChunkRepository {
  suspend fun replaceForNote(noteId: Long, chunks: List<Chunk>): List<Chunk>

  suspend fun getForNote(noteId: Long): List<Chunk>

  /**
   * Chunks whose ids are in [ids], in no particular order.
   *
   * An empty [ids] returns an empty list without querying storage. Used by retrieval to map a
   * bounded set of embedding neighbours to their sources with one query.
   */
  suspend fun getByIds(ids: List<Long>): List<Chunk>

  /** Removes the note's chunks and their embeddings. The note itself is kept. */
  suspend fun deleteForNote(noteId: Long)
}
