package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.NoteTagEntity
import com.thoughts.app.data.objectbox.entity.NoteTagEntity_
import com.thoughts.app.data.objectbox.entity.TagEntity
import com.thoughts.app.data.objectbox.entity.TagEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.normalizeTagName
import com.thoughts.app.domain.repository.TagNameConflictException
import com.thoughts.app.domain.repository.TagRepository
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

class TagRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), TagRepository {

  private val tags: Box<TagEntity> = store.boxFor(TagEntity::class.java)
  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)

  /**
   * Observation uses the same revision-counter pattern as [NoteRepositoryImpl]: the singleton
   * repository is the only writer, so bumping after a successful write is deterministic and avoids
   * the ObjectBox 5.x reactive-query API.
   */
  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<Tag>> =
    revisions
      .flatMapConcat { flow { emit(queryAllTags()) } }
      .distinctUntilChanged()

  override suspend fun create(tag: Tag): Tag {
    val created = transaction {
      val displayName = tag.name.trim()
      require(displayName.isNotEmpty()) { "Tag name must not be blank" }
      if (findEntityByName(displayName) != null) {
        throw TagNameConflictException(displayName)
      }
      val entity = tag.copy(id = 0, name = displayName).toEntity()
      entity.id = tags.put(entity)
      entity.toDomain()
    }
    invalidate()
    return created
  }

  override suspend fun getOrCreate(name: String, createdAt: Long): Tag {
    var created = false
    val tag = transaction {
      val displayName = name.trim()
      require(displayName.isNotEmpty()) { "Tag name must not be blank" }
      val existing = findEntityByName(displayName)
      if (existing != null) {
        existing.toDomain()
      } else {
        val entity = TagEntity(
          name = displayName,
          normalizedName = normalizeTagName(displayName),
          createdAt = createdAt,
        )
        entity.id = tags.put(entity)
        created = true
        entity.toDomain()
      }
    }
    if (created) invalidate()
    return tag
  }

  override suspend fun get(id: Long): Tag? = read { tags.get(id)?.toDomain() }

  override suspend fun findByName(name: String): Tag? = read {
    findEntityByName(name)?.toDomain()
  }

  override suspend fun listAll(): List<Tag> = queryAllTags()

  override suspend fun update(tag: Tag): Tag {
    val updated = transaction {
      val entity = tags.get(tag.id) ?: throw IllegalArgumentException("Tag ${tag.id} does not exist")
      val displayName = tag.name.trim()
      require(displayName.isNotEmpty()) { "Tag name must not be blank" }

      val colliding = findEntityByName(displayName)
      if (colliding != null && colliding.id != tag.id) {
        throw TagNameConflictException(displayName)
      }

      entity.name = displayName
      entity.normalizedName = normalizeTagName(displayName)
      entity.createdAt = tag.createdAt
      tags.put(entity)
      entity.toDomain()
    }
    invalidate()
    return updated
  }

  override suspend fun delete(id: Long): Boolean {
    var removedLinks = false
    val deleted = transaction {
      val noteTagIds = noteTags.query(NoteTagEntity_.tagId.equal(id)).build().use { it.findIds() }
      noteTags.removeByIds(noteTagIds.toList())
      removedLinks = noteTagIds.isNotEmpty()
      tags.remove(id)
    }
    if (deleted || removedLinks) invalidate()
    return deleted
  }

  private suspend fun queryAllTags(): List<Tag> = read {
    tags.query().order(TagEntity_.normalizedName).build().use { query ->
      query.find().map(TagEntity::toDomain)
    }
  }

  private fun findEntityByName(name: String): TagEntity? =
    tags.query(TagEntity_.normalizedName.equal(normalizeTagName(name))).build().use { it.findFirst() }

  private fun invalidate() {
    revisions.update { it + 1 }
  }

  override fun notifyExternalWrite() = invalidate()
}
