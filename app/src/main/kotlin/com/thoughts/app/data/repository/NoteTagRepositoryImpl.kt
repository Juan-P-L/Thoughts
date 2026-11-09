package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.NoteTagEntity
import com.thoughts.app.data.objectbox.entity.NoteTagEntity_
import com.thoughts.app.data.objectbox.entity.TagEntity
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.repository.NoteTagRepository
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

class NoteTagRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), NoteTagRepository {

  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)
  private val tags: Box<TagEntity> = store.boxFor(TagEntity::class.java)

  /**
   * Observation uses the revision-counter pattern established by [NoteRepositoryImpl]. Only writes
   * through this repository bump the counter; a note purge deletes links inside the note repository
   * without notifying this one, and the list builder ignores those stale links until the next tag
   * write re-queries.
   */
  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<NoteTag>> =
    revisions
      .flatMapConcat { flow { emit(queryAllLinks()) } }
      .distinctUntilChanged()

  override suspend fun add(noteId: Long, tagId: Long, createdAt: Long): NoteTag {
    var created = false
    val link = transaction {
      val existing = noteTags
        .query(NoteTagEntity_.noteId.equal(noteId))
        .equal(NoteTagEntity_.tagId, tagId)
        .build()
        .use { it.findFirst() }
      if (existing != null) {
        existing.toDomain()
      } else {
        val entity = NoteTagEntity(noteId = noteId, tagId = tagId, createdAt = createdAt)
        entity.id = noteTags.put(entity)
        created = true
        entity.toDomain()
      }
    }
    if (created) invalidate()
    return link
  }

  override suspend fun remove(noteId: Long, tagId: Long): Boolean {
    val removed = transaction {
      val ids = noteTags
        .query(NoteTagEntity_.noteId.equal(noteId))
        .equal(NoteTagEntity_.tagId, tagId)
        .build()
        .use { it.findIds() }
      if (ids.isEmpty()) {
        false
      } else {
        noteTags.removeByIds(ids.toList())
        true
      }
    }
    if (removed) invalidate()
    return removed
  }

  override suspend fun tagsForNote(noteId: Long): List<Tag> = read {
    val tagIds = noteTags
      .query(NoteTagEntity_.noteId.equal(noteId))
      .build()
      .use { query -> query.find().map { it.tagId }.distinct() }
    if (tagIds.isEmpty()) {
      emptyList()
    } else {
      tags.get(tagIds).map(TagEntity::toDomain)
    }
  }

  override suspend fun noteIdsForTag(tagId: Long): List<Long> = read {
    noteTags.query(NoteTagEntity_.tagId.equal(tagId)).build().use { query ->
      query.find().map { it.noteId }.distinct()
    }
  }

  override suspend fun deleteForNote(noteId: Long) {
    val removed = transaction {
      val ids = noteTags.query(NoteTagEntity_.noteId.equal(noteId)).build().use { it.findIds() }
      if (ids.isEmpty()) {
        false
      } else {
        noteTags.removeByIds(ids.toList())
        true
      }
    }
    if (removed) invalidate()
  }

  private suspend fun queryAllLinks(): List<NoteTag> = read {
    noteTags
      .query()
      .order(NoteTagEntity_.noteId)
      .order(NoteTagEntity_.tagId)
      .build()
      .use { query -> query.find().map(NoteTagEntity::toDomain) }
  }

  private fun invalidate() {
    revisions.update { it + 1 }
  }

  override fun notifyExternalWrite() = invalidate()
}
