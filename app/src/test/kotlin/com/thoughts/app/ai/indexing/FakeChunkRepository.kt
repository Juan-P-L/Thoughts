package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.repository.ChunkRepository

/** In-memory [ChunkRepository] with inspectable writes and injectable failures. */
class FakeChunkRepository : ChunkRepository {
  val replaced = mutableMapOf<Long, List<Chunk>>()
  val deleted = mutableListOf<Long>()

  var failReplace: Boolean = false
  var failDelete: Boolean = false
  var onReplace: (suspend () -> Unit)? = null

  override suspend fun replaceForNote(noteId: Long, chunks: List<Chunk>): List<Chunk> {
    onReplace?.invoke()
    if (failReplace) throw IllegalStateException("chunk write failed")
    replaced[noteId] = chunks
    return chunks.mapIndexed { index, chunk -> chunk.copy(id = index + 1L) }
  }

  override suspend fun getForNote(noteId: Long): List<Chunk> = replaced[noteId].orEmpty()

  override suspend fun getByIds(ids: List<Long>): List<Chunk> {
    if (ids.isEmpty()) return emptyList()
    val wanted = ids.toSet()
    return replaced.values.flatten().filter { it.id in wanted }
  }

  override suspend fun deleteForNote(noteId: Long) {
    if (failDelete) throw IllegalStateException("chunk delete failed")
    deleted.add(noteId)
    replaced.remove(noteId)
  }
}
