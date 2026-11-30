package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.IndexManifest
import kotlinx.coroutines.flow.Flow

/**
 * Storage for the single index manifest row. [upsert] reuses the existing row id so the database
 * never accumulates manifests.
 */
interface IndexManifestRepository {
  suspend fun get(): IndexManifest?

  suspend fun upsert(manifest: IndexManifest): IndexManifest

  /**
   * Atomically transforms the latest row in a write transaction. The transform must not suspend or
   * perform external work. Returning an equal value avoids a write and an observation event.
   */
  suspend fun update(transform: (IndexManifest?) -> IndexManifest): IndexManifest

  /** Emits immediately and re-queries after successful writes. */
  fun observe(): Flow<IndexManifest?>
}
