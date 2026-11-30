package com.thoughts.app.ai.indexing

import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shared by automatic chunks, automatic embeddings and each manual chunk+embed sequence. */
@Singleton
class IndexStageRunner(private val beforeStage: suspend () -> Unit = {}) : com.thoughts.app.domain.index.IndexMutationGate {
  private val mutex = Mutex()
  override suspend fun <T> run(block: suspend () -> T): T = mutex.withLock { beforeStage(); block() }
}
