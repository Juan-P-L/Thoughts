package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.ModelPackEntity
import com.thoughts.app.data.objectbox.entity.ModelPackEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.repository.ModelPackRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class ModelPackRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), ModelPackRepository {

  private val packs: Box<ModelPackEntity> = store.boxFor(ModelPackEntity::class.java)

  /**
   * Readiness observation uses the same revision-counter pattern as the note and tag repositories:
   * this singleton repository is the only writer, so bumping after a successful write is
   * deterministic and avoids the ObjectBox 5.x reactive-query API. The initial value emits at once.
   */
  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<ModelPack>> =
    revisions
      .flatMapConcat { flow { emit(queryAll()) } }
      .distinctUntilChanged()

  override suspend fun upsert(pack: ModelPack): ModelPack {
    val saved = transaction {
      val existing = findByRole(pack.role)
      val entity = pack.copy(id = existing?.id ?: 0).toEntity()
      entity.id = packs.put(entity)
      entity.toDomain()
    }
    invalidate()
    return saved
  }

  override suspend fun getByRole(role: ModelPackRole): ModelPack? = read {
    findByRole(role)?.toDomain()
  }

  override suspend fun listAll(): List<ModelPack> = queryAll()

  override suspend fun delete(id: Long): Boolean {
    val removed = read { packs.remove(id) }
    if (removed) invalidate()
    return removed
  }

  private suspend fun queryAll(): List<ModelPack> = read {
    packs.query().order(ModelPackEntity_.role).build().use { query ->
      query.find().map(ModelPackEntity::toDomain)
    }
  }

  private fun findByRole(role: ModelPackRole): ModelPackEntity? =
    packs.query(ModelPackEntity_.role.equal(role.name)).build().use { it.findFirst() }

  private fun invalidate() {
    revisions.update { it + 1 }
  }
}
