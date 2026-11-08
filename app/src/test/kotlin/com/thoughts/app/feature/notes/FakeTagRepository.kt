package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.normalizeTagName
import com.thoughts.app.domain.repository.TagNameConflictException
import com.thoughts.app.domain.repository.TagRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** In-memory [TagRepository] with the same case-insensitive identity and observation contract. */
class FakeTagRepository : TagRepository {
  private val tags = MutableStateFlow<List<Tag>>(emptyList())
  private val revisions = MutableStateFlow(0L)
  private var nextId = 1L

  override suspend fun create(tag: Tag): Tag {
    val displayName = tag.name.trim()
    require(displayName.isNotEmpty()) { "Tag name must not be blank" }
    if (findByName(displayName) != null) throw TagNameConflictException(displayName)
    val created = tag.copy(id = nextId++, name = displayName)
    tags.update { it + created }
    invalidate()
    return created
  }

  override suspend fun getOrCreate(name: String, createdAt: Long): Tag {
    val displayName = name.trim()
    require(displayName.isNotEmpty()) { "Tag name must not be blank" }
    findByName(displayName)?.let { existing -> return existing }
    val created = Tag(id = nextId++, name = displayName, createdAt = createdAt)
    tags.update { it + created }
    invalidate()
    return created
  }

  override suspend fun get(id: Long): Tag? = tags.value.firstOrNull { it.id == id }

  override suspend fun findByName(name: String): Tag? {
    val normalized = normalizeTagName(name)
    return tags.value.firstOrNull { normalizeTagName(it.name) == normalized }
  }

  override suspend fun listAll(): List<Tag> = sortedTags()

  override suspend fun update(tag: Tag): Tag {
    val displayName = tag.name.trim()
    require(displayName.isNotEmpty()) { "Tag name must not be blank" }
    val colliding = findByName(displayName)
    if (colliding != null && colliding.id != tag.id) throw TagNameConflictException(displayName)
    val updated = tag.copy(name = displayName)
    tags.update { all -> all.map { if (it.id == updated.id) updated else it } }
    invalidate()
    return updated
  }

  override suspend fun delete(id: Long): Boolean {
    val existed = tags.value.any { it.id == id }
    if (!existed) return false
    tags.update { all -> all.filterNot { it.id == id } }
    invalidate()
    return true
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<Tag>> =
    revisions
      .flatMapConcat { flow { emit(sortedTags()) } }
      .distinctUntilChanged()

  private fun sortedTags(): List<Tag> =
    tags.value.sortedWith(
      compareBy<Tag> { tag -> normalizeTagName(tag.name) }.thenBy { tag -> tag.id },
    )

  private fun invalidate() {
    revisions.update { it + 1 }
  }
}
