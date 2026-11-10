package com.thoughts.app.feature.transform

import com.thoughts.app.domain.ai.GeneratedNoteDraft
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin

/** Records save drafts and returns a synthetic `origin = AI` note. */
class FakeGeneratedNoteRepository : GeneratedNoteRepository {
  private var nextNoteId = 1L

  val drafts: MutableList<GeneratedNoteDraft> = mutableListOf()
  var failure: Throwable? = null

  override suspend fun save(draft: GeneratedNoteDraft): Note {
    failure?.let { throw it }
    drafts += draft
    return Note(
      id = nextNoteId++,
      title = draft.title,
      bodyMarkdown = draft.bodyMarkdown,
      origin = NoteOrigin.AI,
      createdAt = draft.createdAt,
      updatedAt = draft.createdAt,
      indexState = IndexState.STALE,
      aiResultId = nextNoteId,
    )
  }
}
