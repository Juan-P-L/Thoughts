package com.thoughts.app.ai.setup

import com.thoughts.app.ai.di.ApplicationScope
import com.thoughts.app.ai.download.ModelPackDownloader
import com.thoughts.app.domain.index.EmbeddingScheduler
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.setup.ModelSetup
import javax.inject.Inject
import com.thoughts.app.domain.index.IndexRecovery
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Application-scoped owner of the one-at-a-time setup session.
 *
 * `downloadAll()` starts the language pack first and only starts the embedding pack when the
 * language pack reached `Installed`/`AlreadyInstalled`. When the embedding pack becomes available
 * it also asks [EmbeddingScheduler] to embed the backlog, so notes that were chunked before the
 * model existed do not wait for the next edit. A second call while the session is active is a
 * no-op, so duplicate taps cannot start a second engine session. The session runs on the
 * application scope, so leaving the setup screen does not cancel it; a process kill does.
 *
 * License acceptance is enforced by the caller (`AiSetupViewModel.downloadAll()` and the button
 * enabled state); this coordinator assumes the caller already gated the call.
 */
@Singleton
class ModelSetupCoordinator @Inject constructor(
  private val downloader: ModelPackDownloader,
  private val embeddingScheduler: EmbeddingScheduler,
  @param:ApplicationScope private val scope: CoroutineScope,
  private val recovery: IndexRecovery = IndexRecovery {},
) : ModelSetup {

  override val status: StateFlow<ModelPackDownloadStatus> = downloader.status

  private val _sessionActive = MutableStateFlow(false)
  override val sessionActive: StateFlow<Boolean> = _sessionActive.asStateFlow()

  private val lock = Any()
  private var job: Job? = null

  override fun downloadAll() {
    synchronized(lock) {
      if (_sessionActive.value) return
      _sessionActive.value = true
      job =
        scope.launch {
          try {
            val language = downloader.download(ModelPackRole.LLM)
            if (
              language is ModelPackDownloadStatus.Installed ||
                language is ModelPackDownloadStatus.AlreadyInstalled
            ) {
              val embedding = downloader.download(ModelPackRole.EMBEDDING)
              if (
                embedding is ModelPackDownloadStatus.Installed ||
                  embedding is ModelPackDownloadStatus.AlreadyInstalled
              ) {
                // End of a successful setup session: drain notes that waited for the embedder.
                embeddingScheduler.embedPending()
                recovery.request()
              }
            }
          } finally {
            synchronized(lock) {
              _sessionActive.value = false
              job = null
            }
          }
        }
    }
  }

  override fun cancel() {
    synchronized(lock) { job?.cancel() }
  }
}
