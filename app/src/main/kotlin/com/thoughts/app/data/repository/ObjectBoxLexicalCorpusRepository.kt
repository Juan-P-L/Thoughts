package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.LexicalCorpusRepository
import com.thoughts.app.domain.repository.LexicalDocument
import io.objectbox.BoxStore
import java.security.MessageDigest
import java.util.concurrent.Callable
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class ObjectBoxLexicalCorpusRepository @Inject constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
) : ObjectBoxRepository(store, dispatcher), LexicalCorpusRepository {
  private val notes = store.boxFor(NoteEntity::class.java)
  private val chunks = store.boxFor(ChunkEntity::class.java)

  override suspend fun snapshot(): List<LexicalDocument> {
    val context = currentCoroutineContext()
    context.ensureActive()
    return read {
      store.callInReadTx(Callable {
        context.ensureActive()
        val activeNotes = notes.query().build().use { it.find() }.filter { note ->
          context.ensureActive()
          note.id > 0 && note.deletedAt == null &&
            (note.indexState == IndexState.CHUNKED.name || note.indexState == IndexState.INDEXED.name)
        }.associateBy { it.id }
        chunks.query().build().use { it.find() }.mapNotNull { entity ->
          context.ensureActive()
          val note = activeNotes[entity.noteId] ?: return@mapNotNull null
          val chunk = entity.toDomain()
          if (chunk.id <= 0 || chunk.noteId <= 0 || chunk.ordinal < 0 ||
            chunk.indexVersion != CURRENT_CHUNK_VERSION || chunk.startOffset < 0 ||
            chunk.startOffset >= chunk.endOffset || chunk.endOffset > note.bodyMarkdown.length ||
            note.bodyMarkdown.substring(chunk.startOffset, chunk.endOffset) != chunk.text) {
            return@mapNotNull null
          }
          val hash = MessageDigest.getInstance("SHA-256").digest(chunk.text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
          if (hash != chunk.contentHash) return@mapNotNull null
          LexicalDocument(chunk, note.title)
        }
      })
    }
  }
}
