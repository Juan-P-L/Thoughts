package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.repository.IndexManifestRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** In-memory [IndexManifestRepository] that records every upsert and observes immediately. */
class FakeIndexManifestRepository : IndexManifestRepository {
  var manifest: IndexManifest? = null
  val upserts = mutableListOf<IndexManifest>()

  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observe(): Flow<IndexManifest?> =
    revisions
      .flatMapConcat { flow { emit(manifest) } }
      .distinctUntilChanged()

  override suspend fun get(): IndexManifest? = manifest

  var beforeUpdate: (() -> Unit)? = null

  override suspend fun update(transform: (IndexManifest?) -> IndexManifest): IndexManifest {
    beforeUpdate?.invoke()
    val updated = transform(manifest)
    return if (updated == manifest) updated else upsert(updated)
  }

  override suspend fun upsert(manifest: IndexManifest): IndexManifest {
    upserts.add(manifest)
    this.manifest = manifest
    revisions.update { it + 1 }
    return manifest
  }
}
