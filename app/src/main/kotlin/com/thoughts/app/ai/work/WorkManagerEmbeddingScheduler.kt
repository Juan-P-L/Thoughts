package com.thoughts.app.ai.work

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.thoughts.app.domain.index.EmbeddingScheduler
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * WorkManager-backed [EmbeddingScheduler].
 *
 * One unique one-time request per note (`REPLACE`), so a newer chunk set cancels an obsolete run
 * instead of racing it, and one unique backlog request (`KEEP`) so repeated install or save events
 * cannot pile up backlog passes.
 *
 * There are deliberately no constraints: embedding is short, local, and requires the model pack to be
 * present, so a battery or storage constraint would only make Ask readiness conditional on charging
 * state. Enqueue failures are swallowed because scheduling happens on the editor path and must never
 * throw into a save.
 */
@Singleton
class WorkManagerEmbeddingScheduler
@Inject
constructor(
  @param:ApplicationContext private val context: Context,
) : EmbeddingScheduler {

  override fun embedNote(noteId: Long) {
    try {
      WorkManager.getInstance(context)
        .enqueueUniqueWork(
          EmbeddingWorkNames.forNote(noteId),
          ExistingWorkPolicy.REPLACE,
          OneTimeWorkRequestBuilder<EmbeddingWorker>()
            .setInputData(EmbeddingWorker.noteInput(noteId))
            .build(),
        )
    } catch (_: Exception) {
      // A scheduling failure must not fail the save that triggered it.
    }
  }

  override fun embedPending() {
    try {
      WorkManager.getInstance(context)
        .enqueueUniqueWork(
          EmbeddingWorkNames.BACKLOG,
          ExistingWorkPolicy.KEEP,
          OneTimeWorkRequestBuilder<EmbeddingWorker>().build(),
        )
    } catch (_: Exception) {
      // The next install or note save schedules again.
    }
  }
}
