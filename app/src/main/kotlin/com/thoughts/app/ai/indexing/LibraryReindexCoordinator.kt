package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.domain.index.LibraryReindexState
import com.thoughts.app.domain.index.ReindexFailure
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext

/** Finite snapshot rebuild. No scheduler admission is counted as completed indexing. */
class LibraryReindexCoordinator(
  private val scope: CoroutineScope,
  private val notes: NoteRepository,
  private val manifests: IndexManifestRepository,
  private val stages: IndexStageRunner,
  private val preflight: suspend () -> Boolean,
  private val chunk: suspend (Long) -> IndexResult,
  private val embed: suspend (Long) -> EmbedResult,
  private val checkpoint: ReindexCheckpoint = NoReindexCheckpoint,
  private val clock: () -> Long = System::currentTimeMillis,
) : LibraryReindexer {
  private val admission = Any()
  private var job: Job? = null
  private var completionAdmitted = false
  @Volatile private var cancelRequested = false
  private val mutableState = MutableStateFlow(LibraryReindexState())
  override val state: StateFlow<LibraryReindexState> = mutableState

  override fun start(): Boolean = synchronized(admission) {
    if (job != null) return false
    completionAdmitted = false
    cancelRequested = false
    mutableState.value = LibraryReindexState(phase = ReindexPhase.PREPARING)
    val next = scope.launch(start = CoroutineStart.LAZY) {
      var terminal = ReindexPhase.FAILED
      var failure: ReindexFailure? = null
      var completionCommitted = false
      try {
        if (!preflight()) {
          failure = ReindexFailure.SETUP_REQUIRED
        } else {
          checkpoint.write(true)
          val snapshot = eligible()
          coroutineContext.ensureActive()
          mutableState.value = LibraryReindexState(ReindexPhase.RUNNING, total = snapshot.size)
          if (snapshot.isEmpty()) {
            terminal = ReindexPhase.NO_WORK
          } else {
            for (note in snapshot) {
              coroutineContext.ensureActive()
              val outcome = stages.run {
                if (!sameRevision(note, notes.get(note.id))) return@run Result.SUPERSEDED
                if (!preflight()) return@run Result.SETUP_REQUIRED
                try {
                  val chunkResult = chunk(note.id)
                  if (markChangedRevisionStale(note)) return@run Result.SUPERSEDED
                  when (chunkResult.outcome) {
                    IndexOutcome.FAILED -> Result.FAILED
                    IndexOutcome.SUPERSEDED, IndexOutcome.SKIPPED, IndexOutcome.NOT_INDEXED -> Result.SUPERSEDED
                    IndexOutcome.CHUNKED -> {
                      if (!sameRevision(note, notes.get(note.id))) Result.SUPERSEDED
                      else {
                        val result = embed(note.id)
                        val changed = markChangedRevisionStale(note)
                        when {
                          result.failure == EmbedFailure.UNAVAILABLE -> Result.UNAVAILABLE
                          changed -> Result.SUPERSEDED
                          result.outcome == EmbedOutcome.INDEXED -> Result.INDEXED
                          result.outcome == EmbedOutcome.FAILED -> Result.FAILED
                          else -> Result.SUPERSEDED
                        }
                      }
                    }
                  }
                } catch (cancelled: CancellationException) {
                  // Only this unfinished, still-current revision needs another normal pass.
                  withContext(NonCancellable) {
                    try {
                      if (sameRevision(note, notes.get(note.id))) {
                        notes.setIndexStateIfBodyUnchanged(note.id, note.bodyMarkdown, IndexState.STALE)
                      }
                    } catch (_: Exception) { /* Typed run failure below; never expose note content. */ }
                  }
                  throw cancelled
                } catch (_: Exception) {
                  try {
                    if (sameRevision(note, notes.get(note.id))) notes.setIndexStateIfBodyUnchanged(note.id, note.bodyMarkdown, IndexState.FAILED)
                  } catch (_: Exception) { /* Disk may reject the failure marker too. */ }
                  Result.FAILED
                }
              }
              coroutineContext.ensureActive()
              if (outcome == Result.SETUP_REQUIRED) {
                failure = ReindexFailure.SETUP_REQUIRED
                break
              }
              val current = mutableState.value
              mutableState.value = current.copy(
                processed = current.processed + 1,
                indexed = current.indexed + if (outcome == Result.INDEXED) 1 else 0,
                failed = current.failed + if (outcome == Result.FAILED || outcome == Result.UNAVAILABLE) 1 else 0,
                superseded = current.superseded + if (outcome == Result.SUPERSEDED) 1 else 0,
              )
              if (outcome == Result.UNAVAILABLE) {
                failure = ReindexFailure.SETUP_REQUIRED
                break
              }
            }
            val completed = mutableState.value
            if (failure == null && completed.failed == 0) {
              val final = eligible()
              if (completed.indexed == snapshot.size && sameSnapshot(snapshot, final) &&
                final.all { it.indexState == IndexState.INDEXED }) {
                val runContext = coroutineContext
                synchronized(admission) {
                  // Linearization point shared with Cancel. Once completion wins admission,
                  // its atomic manifest write must finish before ownership can be released.
                  runContext.ensureActive()
                  completionAdmitted = true
                }
                // Never hold the admission monitor across suspending repository IO.
                withContext(NonCancellable) {
                  manifests.update { current ->
                    // A real successful embed stage owns the other markers. Never invent them.
                    requireNotNull(current).copy(lastFullIndexAt = clock())
                  }
                  completionCommitted = true
                }
              }
              terminal = ReindexPhase.COMPLETED
            } else if (failure == null) {
              failure = ReindexFailure.OPERATION_FAILED
            }
          }
        }
      } catch (_: CancellationException) {
        terminal = if (completionCommitted) ReindexPhase.COMPLETED else ReindexPhase.CANCELLED
      } catch (_: Exception) {
        failure = ReindexFailure.OPERATION_FAILED
      } finally {
        withContext(NonCancellable) {
          if (completionCommitted || terminal == ReindexPhase.NO_WORK || cancelRequested) {
            try { checkpoint.write(false) }
            catch (_: Exception) { failure = ReindexFailure.OPERATION_FAILED; terminal = ReindexPhase.FAILED }
          }
        }
        synchronized(admission) {
          // A Cancel admitted before finalization wins. A committed completion cannot
          // be relabelled CANCELLED, even if its parent scope ended during repository IO.
          if (!completionCommitted && mutableState.value.phase == ReindexPhase.CANCELLING) {
            terminal = ReindexPhase.CANCELLED
          }
          mutableState.value = mutableState.value.copy(phase = terminal, failure = failure)
        }
      }
    }
    job = next
    next.invokeOnCompletion {
      synchronized(admission) {
        if (job === next) {
          if (mutableState.value.active) {
            mutableState.value = mutableState.value.copy(phase = ReindexPhase.CANCELLED)
          }
          job = null
        }
      }
    }
    next.start()
    true
  }

  override fun cancel() = synchronized(admission) {
    if (!completionAdmitted && mutableState.value.active) {
      job?.let {
        cancelRequested = true
        mutableState.value = mutableState.value.copy(phase = ReindexPhase.CANCELLING)
        it.cancel()
      }
    }
    Unit
  }

  private suspend fun eligible(): List<Note> = notes.listActive()
    .filter { it.deletedAt == null && it.bodyMarkdown.isNotBlank() }.sortedBy { it.id }

  private enum class Result { INDEXED, FAILED, SUPERSEDED, UNAVAILABLE, SETUP_REQUIRED }

  private fun sameRevision(expected: Note, current: Note?): Boolean =
    current != null && current.deletedAt == null && expected.id == current.id &&
      expected.bodyMarkdown == current.bodyMarkdown && expected.title == current.title &&
      expected.updatedAt == current.updatedAt

  private suspend fun markChangedRevisionStale(expected: Note): Boolean {
    val current = notes.get(expected.id)
    if (sameRevision(expected, current)) return false
    if (current != null && current.deletedAt == null) {
      // Embedding input includes title. Legacy body CAS alone cannot reject title-only edits.
      // Stage ownership excludes a competing index pass while this newer revision is repaired.
      notes.setIndexStateIfBodyUnchanged(current.id, current.bodyMarkdown, IndexState.STALE)
    }
    return true
  }

  private fun sameSnapshot(left: List<Note>, right: List<Note>): Boolean =
    left.size == right.size && left.indices.all { sameRevision(left[it], right[it]) }

}
