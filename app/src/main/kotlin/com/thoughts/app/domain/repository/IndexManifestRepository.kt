package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.IndexManifest

/**
 * Storage for the single index manifest row. [upsert] reuses the existing row id so the database
 * never accumulates manifests.
 */
interface IndexManifestRepository {
  suspend fun get(): IndexManifest?

  suspend fun upsert(manifest: IndexManifest): IndexManifest
}
