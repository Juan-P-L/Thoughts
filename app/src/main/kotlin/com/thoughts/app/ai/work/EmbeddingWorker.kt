package com.thoughts.app.ai.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.ListenableWorker
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.await
import androidx.work.workDataOf
import com.thoughts.app.ai.indexing.IndexStageRunner
import com.thoughts.app.ai.indexing.EmbedNoteUseCase
import com.thoughts.app.domain.repository.NoteRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Plain WorkManager entry point; discovery dispatches independent, bounded per-note work. */
class EmbeddingWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {
  override suspend fun doWork(): ListenableWorker.Result = withContext(Dispatchers.IO) {
    val entryPoint = EntryPointAccessors.fromApplication(applicationContext, EmbeddingWorkerEntryPoint::class.java)
    val coordinator = EmbeddingWorkCoordinator(
      preflight = { entryPoint.embeddingPackPreflight().isAvailable() },
      embed = { id -> entryPoint.indexStageRunner().run { entryPoint.embedNoteUseCase().invoke(id) } },
      activeNotes = { entryPoint.noteRepository().listActive() },
      enqueueKeepingExisting = { noteId ->
        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
          EmbeddingWorkNames.forNote(noteId),
          ExistingWorkPolicy.KEEP,
          OneTimeWorkRequestBuilder<EmbeddingWorker>().setInputData(noteInput(noteId)).build(),
        ).await()
      },
    )
    val noteId = inputData.getLong(EmbeddingWorkNames.KEY_NOTE_ID, -1L)
    when (if (noteId > 0) coordinator.note(noteId, runAttemptCount) else coordinator.backlog()) {
      EmbeddingWorkResult.SUCCESS -> ListenableWorker.Result.success()
      EmbeddingWorkResult.FAILURE -> ListenableWorker.Result.failure()
      EmbeddingWorkResult.RETRY -> ListenableWorker.Result.retry()
    }
  }

  companion object {
    const val BACKLOG_LIMIT = EmbeddingWorkCoordinator.BACKLOG_LIMIT
    const val MAX_ATTEMPTS = EmbeddingWorkCoordinator.MAX_ATTEMPTS
    fun noteInput(noteId: Long): androidx.work.Data = workDataOf(EmbeddingWorkNames.KEY_NOTE_ID to noteId)
  }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface EmbeddingWorkerEntryPoint {
  fun indexStageRunner(): IndexStageRunner
  fun embedNoteUseCase(): EmbedNoteUseCase
  fun noteRepository(): NoteRepository
  fun embeddingPackPreflight(): EmbeddingPackPreflight
}
