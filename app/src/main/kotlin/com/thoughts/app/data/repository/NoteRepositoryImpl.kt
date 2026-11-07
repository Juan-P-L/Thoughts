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
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.NoteRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

class NoteRepositoryImpl @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), NoteRepository {

  private val notes: Box<NoteEntity> = store.boxFor(NoteEntity::class.java)
  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)
  private val chunks: Box<ChunkEntity> = store.boxFor(ChunkEntity::class.java)
  private val embeddings: Box<EmbeddingEntity> = store.boxFor(EmbeddingEntity::class.java)

  override suspend fun create(note: Note): Note = read {
    val entity = note.copy(id = 0).toEntity()
    entity.id = notes.put(entity)
    entity.toDomain()
  }

  override suspend fun update(note: Note): Note = read {
    require(note.id != 0L) { "Cannot update a note without an id" }
    check(notes.get(note.id) != null) { "Note ${note.id} does not exist" }
    notes.put(note.toEntity())
    note
  }

  override suspend fun get(id: Long): Note? = read { notes.get(id)?.toDomain() }

  override suspend fun listActive(): List<Note> = read {
    notes.query(NoteEntity_.deletedAt.isNull())
      .orderDesc(NoteEntity_.updatedAt)
      .build()
      .use { query -> query.find().map(NoteEntity::toDomain) }
  }

  override suspend fun softDelete(id: Long, deletedAt: Long): Boolean = read {
    val entity = notes.get(id) ?: return@read false
    entity.deletedAt = deletedAt
    notes.put(entity)
    true
  }

  override suspend fun restore(id: Long): Boolean = read {
    val entity = notes.get(id) ?: return@read false
    entity.deletedAt = null
    notes.put(entity)
    true
  }

  override suspend fun purge(id: Long): Boolean = transaction {
    if (notes.get(id) == null) {
      false
    } else {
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
  }
}
