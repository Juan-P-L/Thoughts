package com.thoughts.app.ai.indexing

import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Shared by automatic chunks, automatic embeddings and each manual chunk+embed sequence. */
@Singleton
class IndexStageRunner @Inject constructor() {
  private val mutex = Mutex()
  suspend fun <T> run(block: suspend () -> T): T = mutex.withLock { block() }
}
