package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.repository.EmbeddingRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

class EmbeddingRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), EmbeddingRepository {

  private val embeddings: Box<EmbeddingEntity> = store.boxFor(EmbeddingEntity::class.java)

  override suspend fun put(embedding: Embedding): Embedding {
    // toEntity() validates the 768-float invariant before anything reaches the box; doing it
    // outside the transaction keeps IllegalArgumentException unwrapped.
    val entity = embedding.copy(id = 0).toEntity()
    return transaction {
      val existing = findByChunkAndModel(embedding.chunkId, embedding.modelId)
      if (existing != null) {
        entity.id = existing.id
      }
      entity.id = embeddings.put(entity)
      entity.toDomain()
    }
  }

  override suspend fun getByChunkAndModel(chunkId: Long, modelId: String): Embedding? = read {
    findByChunkAndModel(chunkId, modelId)?.toDomain()
  }

  override suspend fun deleteForChunk(chunkId: Long) = transaction {
    val ids = embeddings.query(EmbeddingEntity_.chunkId.equal(chunkId)).build().use { it.findIds() }
    embeddings.removeByIds(ids.toList())
  }

  override suspend fun deleteForModel(modelId: String) = transaction {
    val ids = embeddings.query(EmbeddingEntity_.modelId.equal(modelId)).build().use { it.findIds() }
    embeddings.removeByIds(ids.toList())
  }

  private fun findByChunkAndModel(chunkId: Long, modelId: String): EmbeddingEntity? =
    embeddings
      .query(
        EmbeddingEntity_.chunkId.equal(chunkId)
          .and(EmbeddingEntity_.modelId.equal(modelId)),
      )
      .build()
      .use { it.findFirst() }
}
