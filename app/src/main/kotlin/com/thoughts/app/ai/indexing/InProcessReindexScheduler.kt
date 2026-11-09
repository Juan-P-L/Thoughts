package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.index.ReindexScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Application-lifetime, in-process [ReindexScheduler].
 *
 * All passes run on one drain coroutine, so two passes never interleave, and requests are held in a
 * set: scheduling the same note while it is still queued runs it once. A note scheduled again after
 * its pass started is queued again, which is what a newer edit needs. The scheduler catches failures
 * because [IndexNoteUseCase] already records them; cancellation is rethrown.
 */
class InProcessReindexScheduler(
  private val scope: CoroutineScope,
  private val indexNote: suspend (Long) -> Unit,
) : ReindexScheduler {

  private val lock = Any()
  private val pending = LinkedHashSet<Long>()
  private var drainJob: Job? = null

  override fun schedule(noteId: Long) {
    synchronized(lock) {
      pending.add(noteId)
      if (drainJob?.isActive != true) {
        drainJob = scope.launch { drain() }
      }
    }
  }

  private suspend fun drain() {
    while (true) {
      val next =
        synchronized(lock) {
          val id = pending.firstOrNull()
          if (id == null) {
            drainJob = null
            null
          } else {
            pending.remove(id)
            id
          }
        } ?: return
      try {
        indexNote(next)
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        // The use case records FAILED; one failing note must not stop the queue.
      }
    }
  }
}
