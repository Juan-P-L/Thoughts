package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.ChunkEntity_
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity_
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity_
import com.thoughts.app.data.objectbox.entity.NoteTagEntity
import com.thoughts.app.data.objectbox.entity.NoteTagEntity_
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.NoteRepository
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

class NoteRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), NoteRepository {

  private val notes: Box<NoteEntity> = store.boxFor(NoteEntity::class.java)
  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)
  private val chunks: Box<ChunkEntity> = store.boxFor(ChunkEntity::class.java)
  private val embeddings: Box<EmbeddingEntity> = store.boxFor(EmbeddingEntity::class.java)

  /**
   * The note list is observed through a revision counter instead of an ObjectBox reactive query.
   *
   * The singleton repository is the only writer, so bumping the counter after each successful write
   * is deterministic and avoids the ObjectBox 5.x reactive-query API. If a later feature writes notes
   * through another path it must emit on the same channel, or this surface has to move to
   * `Query.subscribe()`.
   */
  private val revisions = MutableStateFlow(0L)

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeActive(): Flow<List<Note>> =
    revisions
      .flatMapConcat { flow { emit(queryActiveNotes()) } }
      .distinctUntilChanged()

  override suspend fun create(note: Note): Note {
    val created = read {
      val entity = note.copy(id = 0).toEntity()
      entity.id = notes.put(entity)
      entity.toDomain()
    }
    invalidate()
    return created
  }

  override suspend fun update(note: Note): Note {
    val updated = read {
      require(note.id != 0L) { "Cannot update a note without an id" }
      check(notes.get(note.id) != null) { "Note ${note.id} does not exist" }
      notes.put(note.toEntity())
      note
    }
    invalidate()
    return updated
  }

  override suspend fun get(id: Long): Note? = read { notes.get(id)?.toDomain() }

  override suspend fun getByIds(ids: List<Long>): List<Note> {
    if (ids.isEmpty()) return emptyList()
    return read {
      notes.query(NoteEntity_.id.oneOf(ids.toLongArray()))
        .build()
        .use { query -> query.find().map(NoteEntity::toDomain) }
    }
  }

  override suspend fun setIndexStateIfBodyUnchanged(
    id: Long,
    expectedBodyMarkdown: String,
    indexState: IndexState,
  ): Note? {
    val updated = transaction {
      val entity = notes.get(id) ?: return@transaction null
      if (entity.deletedAt != null) return@transaction null
      if (entity.bodyMarkdown != expectedBodyMarkdown) return@transaction null
      entity.indexState = indexState.name
      notes.put(entity)
      entity.toDomain()
    }
    if (updated != null) invalidate()
    return updated
  }

  override suspend fun listActive(): List<Note> = queryActiveNotes()

  override suspend fun softDelete(id: Long, deletedAt: Long): Boolean {
    val deleted = read {
      val entity = notes.get(id) ?: return@read false
      entity.deletedAt = deletedAt
      notes.put(entity)
      true
    }
    if (deleted) invalidate()
    return deleted
  }

  override suspend fun restore(id: Long): Boolean {
    val restored = read {
      val entity = notes.get(id) ?: return@read false
      entity.deletedAt = null
      notes.put(entity)
      true
    }
    if (restored) invalidate()
    return restored
  }

  override suspend fun purge(id: Long): Boolean {
    val purged = transaction {
      if (notes.get(id) == null) {
        false
      } else {
        removeNoteData(id)
        true
      }
    }
    if (purged) invalidate()
    return purged
  }

  override suspend fun purgeDeletedBefore(cutoffMillis: Long): Int {
    val purged = transaction {
      val ids = notes.query(NoteEntity_.deletedAt.less(cutoffMillis))
        .build()
        .use { it.findIds() }
      ids.forEach(::removeNoteData)
      ids.size
    }
    if (purged > 0) invalidate()
    return purged
  }

  private suspend fun queryActiveNotes(): List<Note> = read {
    notes.query(NoteEntity_.deletedAt.isNull())
      .orderDesc(NoteEntity_.updatedAt)
      .build()
      .use { query -> query.find().map(NoteEntity::toDomain) }
  }

  private fun removeNoteData(id: Long) {
    val chunkIds = chunks.query(ChunkEntity_.noteId.equal(id)).build().use { it.findIds() }
    if (chunkIds.isNotEmpty()) {
      val embeddingIds = embeddings
        .query(EmbeddingEntity_.chunkId.oneOf(chunkIds))
        .build()
        .use { it.findIds() }
      embeddings.removeByIds(embeddingIds.toList())
      chunks.removeByIds(chunkIds.toList())
    }

    val noteTagIds = noteTags
      .query(NoteTagEntity_.noteId.equal(id))
      .build()
      .use { it.findIds() }
    noteTags.removeByIds(noteTagIds.toList())

    notes.remove(id)
  }

  private fun invalidate() {
    revisions.update { it + 1 }
  }

  override fun notifyExternalWrite() = invalidate()
}
