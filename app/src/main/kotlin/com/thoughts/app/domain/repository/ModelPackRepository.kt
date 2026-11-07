package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackRole

/**
 * Storage for model pack metadata. There is exactly one pack per [ModelPackRole]; [upsert] replaces
 * the row for the pack's role.
 */
interface ModelPackRepository {
  suspend fun upsert(pack: ModelPack): ModelPack

  suspend fun getByRole(role: ModelPackRole): ModelPack?

  suspend fun listAll(): List<ModelPack>

  suspend fun delete(id: Long): Boolean
}
