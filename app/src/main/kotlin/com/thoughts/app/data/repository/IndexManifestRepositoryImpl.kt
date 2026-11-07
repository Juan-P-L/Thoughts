package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.IndexManifestEntity
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.repository.IndexManifestRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

class IndexManifestRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), IndexManifestRepository {

  private val manifests: Box<IndexManifestEntity> =
    store.boxFor(IndexManifestEntity::class.java)

  override suspend fun get(): IndexManifest? = read {
    manifests.query().build().use { it.findFirst() }?.toDomain()
  }

  override suspend fun upsert(manifest: IndexManifest): IndexManifest = transaction {
    val existing = manifests.query().build().use { it.findFirst() }
    val entity = manifest.toEntity()
    entity.id = existing?.id ?: 0
    entity.id = manifests.put(entity)
    entity.toDomain()
  }
}
