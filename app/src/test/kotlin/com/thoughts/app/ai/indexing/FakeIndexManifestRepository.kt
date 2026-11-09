package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.repository.IndexManifestRepository

/** In-memory [IndexManifestRepository] that records every upsert. */
class FakeIndexManifestRepository : IndexManifestRepository {
  var manifest: IndexManifest? = null
  val upserts = mutableListOf<IndexManifest>()

  override suspend fun get(): IndexManifest? = manifest

  override suspend fun upsert(manifest: IndexManifest): IndexManifest {
    upserts.add(manifest)
    this.manifest = manifest
    return manifest
  }
}
