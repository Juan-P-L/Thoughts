package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.repository.ModelPackRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** In-memory model-pack repository that records every upsert and observes rows immediately. */
class FakeModelPackRepository : ModelPackRepository {
  private val packs = linkedMapOf<ModelPackRole, ModelPack>()
  private val revisions = MutableStateFlow(0L)
  private var nextId = 1L

  val upserts = mutableListOf<ModelPack>()
  var listAllCalls: Int = 0
    private set

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<ModelPack>> =
    revisions
      .flatMapConcat { flow { emit(packs.values.toList()) } }
      .distinctUntilChanged()

  override suspend fun upsert(pack: ModelPack): ModelPack {
    val existing = packs[pack.role]
    val stored = pack.copy(id = existing?.id ?: nextId++)
    packs[pack.role] = stored
    upserts += stored.copy()
    revisions.update { it + 1 }
    return stored
  }

  override suspend fun getByRole(role: ModelPackRole): ModelPack? = packs[role]

  override suspend fun listAll(): List<ModelPack> {
    listAllCalls += 1
    return packs.values.toList()
  }

  override suspend fun delete(id: Long): Boolean {
    val entry = packs.entries.firstOrNull { it.value.id == id } ?: return false
    packs.remove(entry.key)
    revisions.update { it + 1 }
    return true
  }
}
