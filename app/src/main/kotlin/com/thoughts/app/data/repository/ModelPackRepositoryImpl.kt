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

class ModelPackRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), ModelPackRepository {

  private val packs: Box<ModelPackEntity> = store.boxFor(ModelPackEntity::class.java)

  override suspend fun upsert(pack: ModelPack): ModelPack = transaction {
    val existing = findByRole(pack.role)
    val entity = pack.copy(id = existing?.id ?: 0).toEntity()
    entity.id = packs.put(entity)
    entity.toDomain()
  }

  override suspend fun getByRole(role: ModelPackRole): ModelPack? = read {
    findByRole(role)?.toDomain()
  }

  override suspend fun listAll(): List<ModelPack> = read {
    packs.query().order(ModelPackEntity_.role).build().use { query ->
      query.find().map(ModelPackEntity::toDomain)
    }
  }

  override suspend fun delete(id: Long): Boolean = read { packs.remove(id) }

  private fun findByRole(role: ModelPackRole): ModelPackEntity? =
    packs.query(ModelPackEntity_.role.equal(role.name)).build().use { it.findFirst() }
}
