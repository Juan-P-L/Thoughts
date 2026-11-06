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

class TagRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), TagRepository {

  private val tags: Box<TagEntity> = store.boxFor(TagEntity::class.java)
  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)

  override suspend fun create(tag: Tag): Tag = transaction {
    val displayName = tag.name.trim()
    require(displayName.isNotEmpty()) { "Tag name must not be blank" }
    if (findEntityByName(displayName) != null) {
      throw TagNameConflictException(displayName)
    }
    val entity = tag.copy(id = 0, name = displayName).toEntity()
    entity.id = tags.put(entity)
    entity.toDomain()
  }

  override suspend fun getOrCreate(name: String, createdAt: Long): Tag = transaction {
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
      entity.toDomain()
    }
  }

  override suspend fun get(id: Long): Tag? = read { tags.get(id)?.toDomain() }

  override suspend fun findByName(name: String): Tag? = read {
    findEntityByName(name)?.toDomain()
  }

  override suspend fun listAll(): List<Tag> = read {
    tags.query().order(TagEntity_.normalizedName).build().use { query ->
      query.find().map(TagEntity::toDomain)
    }
  }

  override suspend fun update(tag: Tag): Tag = transaction {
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

  override suspend fun delete(id: Long): Boolean = transaction {
    val noteTagIds = noteTags.query(NoteTagEntity_.tagId.equal(id)).build().use { it.findIds() }
    noteTags.removeByIds(noteTagIds.toList())
    tags.remove(id)
  }

  private fun findEntityByName(name: String): TagEntity? =
    tags.query(TagEntity_.normalizedName.equal(normalizeTagName(name))).build().use { it.findFirst() }
}
