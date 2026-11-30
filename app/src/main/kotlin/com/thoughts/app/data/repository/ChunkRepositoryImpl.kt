package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.ChunkEntity_
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.repository.ChunkRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

class ChunkRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), ChunkRepository {

  private val chunks: Box<ChunkEntity> = store.boxFor(ChunkEntity::class.java)
  private val embeddings: Box<EmbeddingEntity> = store.boxFor(EmbeddingEntity::class.java)

  override suspend fun replaceForNote(noteId: Long, chunks: List<Chunk>): List<Chunk> =
    transaction {
      deleteChunksForNote(noteId)
      chunks.map { chunk ->
        val entity = chunk.copy(id = 0, noteId = noteId).toEntity()
        entity.id = this@ChunkRepositoryImpl.chunks.put(entity)
        entity.toDomain()
      }
    }

  override suspend fun getForNote(noteId: Long): List<Chunk> = read {
    chunks.query(ChunkEntity_.noteId.equal(noteId))
      .order(ChunkEntity_.ordinal)
      .build()
      .use { query -> query.find().map(ChunkEntity::toDomain) }
  }

  override suspend fun getByIds(ids: List<Long>): List<Chunk> {
    if (ids.isEmpty()) return emptyList()
    return read {
      chunks.query(ChunkEntity_.id.oneOf(ids.toLongArray()))
        .build()
        .use { query -> query.find().map(ChunkEntity::toDomain) }
    }
  }

  override suspend fun deleteForNote(noteId: Long) = transaction {
    deleteChunksForNote(noteId)
  }

  private fun deleteChunksForNote(noteId: Long) {
    val chunkIds = chunks.query(ChunkEntity_.noteId.equal(noteId)).build().use { it.findIds() }
    if (chunkIds.isEmpty()) {
      return
    }
    val embeddingIds = embeddings
      .query(EmbeddingEntity_.chunkId.oneOf(chunkIds))
      .build()
      .use { it.findIds() }
    embeddings.removeByIds(embeddingIds.toList())
    chunks.removeByIds(chunkIds.toList())
  }
}
