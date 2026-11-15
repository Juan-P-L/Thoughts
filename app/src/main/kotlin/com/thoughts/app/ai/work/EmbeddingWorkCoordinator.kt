package com.thoughts.app.ai.work

import com.thoughts.app.ai.indexing.EmbedFailure
import com.thoughts.app.ai.indexing.EmbedOutcome
import com.thoughts.app.ai.indexing.EmbedResult
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Model-free work policy, shared by the Android adapter and deterministic regression tests. */
internal class EmbeddingWorkCoordinator(
  private val preflight: suspend () -> Boolean,
  private val embed: suspend (Long) -> EmbedResult,
  private val activeNotes: suspend () -> List<Note>,
  private val enqueueKeepingExisting: suspend (Long) -> Unit,
) {
  suspend fun note(noteId: Long, attempt: Int): EmbeddingWorkResult {
    if (!preflight()) return EmbeddingWorkResult.FAILURE
    val result = embed(noteId)
    return when (result.outcome) {
      EmbedOutcome.INDEXED, EmbedOutcome.SKIPPED, EmbedOutcome.SUPERSEDED -> EmbeddingWorkResult.SUCCESS
      EmbedOutcome.FAILED ->
        if (result.failure == EmbedFailure.UNAVAILABLE || attempt + 1 >= MAX_ATTEMPTS)
          EmbeddingWorkResult.FAILURE
        else EmbeddingWorkResult.RETRY
    }
  }

  suspend fun backlog(): EmbeddingWorkResult {
    // Discovery only: each note owns its retry chain independently of every other note.
    val pending = activeNotes()
      .filter { it.deletedAt == null && it.indexState in setOf(IndexState.CHUNKED, IndexState.INDEXING) }
      .sortedWith(compareBy<Note> { it.updatedAt }.thenBy { it.id })
      .take(BACKLOG_LIMIT)
    for (note in pending) {
      currentCoroutineContext().ensureActive()
      enqueueKeepingExisting(note.id)
    }
    return EmbeddingWorkResult.SUCCESS
  }

  companion object {
    const val BACKLOG_LIMIT = 50
    const val MAX_ATTEMPTS = 3
  }
}

internal enum class EmbeddingWorkResult { SUCCESS, FAILURE, RETRY }
