package com.thoughts.app.data.repository

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.AiResultEntity
import com.thoughts.app.data.objectbox.entity.AiSourceEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.objectbox.mapper.toDomain
import com.thoughts.app.domain.ai.AiSourceDraft
import com.thoughts.app.domain.ai.GeneratedNoteDraft
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.index.ReindexScheduler
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.NoteRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher

/**
 * Transactional save of a user-approved AI summary.
 *
 * One transaction creates the AI Result, one provenance source per draft in rank order, and an
 * active Generated Note (`origin = AI`, `indexState = STALE`, `aiResultId` set), then links the
 * result back to the note. The note list is invalidated and the note is scheduled for indexing only
 * after the transaction commits.
 */
class GeneratedNoteRepositoryImpl
@Inject
constructor(
  store: BoxStore,
  @IoDispatcher dispatcher: CoroutineDispatcher,
  private val noteRepository: NoteRepository,
  private val reindexScheduler: ReindexScheduler,
) : ObjectBoxRepository(store, dispatcher), GeneratedNoteRepository {

  private val notes: Box<NoteEntity> = store.boxFor(NoteEntity::class.java)
  private val results: Box<AiResultEntity> = store.boxFor(AiResultEntity::class.java)
  private val sources: Box<AiSourceEntity> = store.boxFor(AiSourceEntity::class.java)

  override suspend fun save(draft: GeneratedNoteDraft): Note {
    require(draft.jobId != 0L) { "Cannot save an AI result without a job" }
    require(draft.bodyMarkdown.isNotBlank()) { "Cannot save a blank generated note" }

    val saved =
      transaction {
        val result =
          AiResultEntity(
            jobId = draft.jobId,
            contentMarkdown = draft.bodyMarkdown,
            createdAt = draft.createdAt,
            completedAt = draft.createdAt,
          )
        result.id = results.put(result)

        draft.sources.forEachIndexed { index, source ->
          sources.put(source.toEntity(result.id, index))
        }

        val note =
          NoteEntity(
            title = draft.title,
            bodyMarkdown = draft.bodyMarkdown,
            origin = NoteOrigin.AI.name,
            createdAt = draft.createdAt,
            updatedAt = draft.createdAt,
            deletedAt = null,
            indexState = IndexState.STALE.name,
            aiResultId = result.id,
          )
        note.id = notes.put(note)

        result.savedNoteId = note.id
        results.put(result)
        note.toDomain()
      }

    noteRepository.notifyExternalWrite()
    reindexScheduler.schedule(saved.id)
    return saved
  }

  private fun AiSourceDraft.toEntity(resultId: Long, rank: Int): AiSourceEntity =
    AiSourceEntity(
      resultId = resultId,
      noteId = noteId,
      chunkId = null,
      rank = rank,
      excerpt = collapseExcerpt(excerpt),
      noteTitleSnapshot = noteTitle,
    )

  private fun collapseExcerpt(text: String): String =
    text.replace(Regex("\\s+"), " ").trim().take(EXCERPT_MAX_CHARS)

  private companion object {
    const val EXCERPT_MAX_CHARS = 200
  }
}
