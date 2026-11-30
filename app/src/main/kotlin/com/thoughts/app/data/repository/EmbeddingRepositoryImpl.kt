package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.model.Embedding
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.retrieval.EmbeddingNeighbor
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

  /**
   * Runs the HNSW nearest-neighbour query over the persisted 768-dimension COSINE index.
   *
   * Validation happens before `read { }`, so a bad vector or limit never reaches ObjectBox. The
   * `modelId` condition narrows the candidate set to the compiled vector family, matching the write
   * path, and the Kotlin filter is a second guard: a row from a stale family can never be returned
   * even if `deleteForModel` was skipped. The explicit `(distance, chunkId)` sort makes repeated
   * identical queries deterministic; `findWithScores()` must not run with an `order`/`filter`.
   */
  override suspend fun nearestNeighbors(
    queryVector: FloatArray,
    maxResults: Int,
  ): List<EmbeddingNeighbor> {
    require(maxResults > 0) { "maxResults must be positive, was $maxResults" }
    require(queryVector.size == EMBEDDING_DIMENSIONS) {
      "Query vector must contain $EMBEDDING_DIMENSIONS floats, had ${queryVector.size}"
    }
    require(queryVector.all { it.isFinite() }) { "Query vector must contain only finite values" }

    return read {
      embeddings
        .query(
          EmbeddingEntity_.vector
            .nearestNeighbors(queryVector, maxResults)
            .and(EmbeddingEntity_.modelId.equal(EMBEDDING_MODEL_ID)),
        )
        .build()
        .use { query -> query.findWithScores() }
        .asSequence()
        .map { scored ->
          val entity = scored.get()
          EmbeddingNeighbor(
            embeddingId = entity.id,
            chunkId = entity.chunkId,
            modelId = entity.modelId,
            distance = scored.score,
          )
        }
        .filter { neighbor -> neighbor.modelId == EMBEDDING_MODEL_ID }
        .sortedWith(compareBy({ neighbor -> neighbor.distance }, { neighbor -> neighbor.chunkId }))
        .toList()
    }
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
