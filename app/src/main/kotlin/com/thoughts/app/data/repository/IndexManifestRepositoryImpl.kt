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
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

class IndexManifestRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), IndexManifestRepository {

  private val manifests: Box<IndexManifestEntity> =
    store.boxFor(IndexManifestEntity::class.java)

  /** Revision counter for readiness observation; see [ModelPackRepositoryImpl.observeAll]. */
  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observe(): Flow<IndexManifest?> =
    revisions
      .flatMapConcat { flow { emit(queryManifest()) } }
      .distinctUntilChanged()

  override suspend fun get(): IndexManifest? = queryManifest()

  override suspend fun upsert(manifest: IndexManifest): IndexManifest {
    val saved = transaction {
      val existing = manifests.query().build().use { it.findFirst() }
      val entity = manifest.toEntity()
      entity.id = existing?.id ?: 0
      entity.id = manifests.put(entity)
      entity.toDomain()
    }
    invalidate()
    return saved
  }

  override suspend fun update(transform: (IndexManifest?) -> IndexManifest): IndexManifest {
    val (saved, changed) = transaction {
      val existing = manifests.query().build().use { it.findFirst() }
      val current = existing?.toDomain()
      val updated = transform(current)
      if (updated == current) {
        updated to false
      } else {
        val entity = updated.toEntity()
        entity.id = existing?.id ?: 0
        entity.id = manifests.put(entity)
        entity.toDomain() to true
      }
    }
    if (changed) invalidate()
    return saved
  }

  private suspend fun queryManifest(): IndexManifest? = read {
    manifests.query().build().use { it.findFirst() }?.toDomain()
  }

  private fun invalidate() {
    revisions.update { it + 1 }
  }
}
