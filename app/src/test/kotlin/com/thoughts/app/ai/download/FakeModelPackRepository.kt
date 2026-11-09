package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.repository.ModelPackRepository

/** In-memory model-pack repository that records every upsert. */
class FakeModelPackRepository : ModelPackRepository {
  private val packs = linkedMapOf<ModelPackRole, ModelPack>()
  private var nextId = 1L

  val upserts = mutableListOf<ModelPack>()

  override suspend fun upsert(pack: ModelPack): ModelPack {
    val existing = packs[pack.role]
    val stored = pack.copy(id = existing?.id ?: nextId++)
    packs[pack.role] = stored
    upserts += stored.copy()
    return stored
  }

  override suspend fun getByRole(role: ModelPackRole): ModelPack? = packs[role]

  override suspend fun listAll(): List<ModelPack> = packs.values.toList()

  override suspend fun delete(id: Long): Boolean {
    val entry = packs.entries.firstOrNull { it.value.id == id } ?: return false
    packs.remove(entry.key)
    return true
  }
}
