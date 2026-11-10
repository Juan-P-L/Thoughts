package com.thoughts.app.domain.ai

import com.thoughts.app.domain.model.Note

/** One provenance row to persist with a Generated Note. */
data class AiSourceDraft(
  val noteId: Long,
  val noteTitle: String,
  val excerpt: String,
)

/**
 * Everything needed to persist one user-approved AI result.
 *
 * The draft is created only after the user taps Save; the in-memory preview that is discarded is
 * never persisted. [jobId] points at the AI Job that produced the result.
 */
data class GeneratedNoteDraft(
  val jobId: Long,
  val title: String,
  val bodyMarkdown: String,
  val sources: List<AiSourceDraft>,
  val createdAt: Long,
)

/**
 * Atomic save of an AI Result, its provenance sources and the Generated Note.
 *
 * One transaction creates the AI Result, one `AiSource` per draft in rank order, and an active
 * `origin = AI` Note whose `aiResultId` points back at the result. The note is scheduled for
 * indexing after the transaction commits.
 */
interface GeneratedNoteRepository {
  suspend fun save(draft: GeneratedNoteDraft): Note
}
