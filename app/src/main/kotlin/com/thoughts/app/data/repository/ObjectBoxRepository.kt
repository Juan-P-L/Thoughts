package com.thoughts.app.data.repository

import io.objectbox.BoxStore
import java.util.concurrent.Callable
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Shared plumbing for ObjectBox repositories: all work runs on the injected IO dispatcher, and
 * multi-entity writes run in a single transaction that is rolled back if the block throws.
 */
abstract class ObjectBoxRepository(
  protected val store: BoxStore,
  protected val dispatcher: CoroutineDispatcher,
) {
  protected suspend fun <T> read(block: () -> T): T = withContext(dispatcher) { block() }

  /**
   * Runs [block] in a write transaction and returns its result.
   *
   * `callInTx` aborts (rolls back) the transaction when [block] throws, unlike
   * `callInTxNoException`. Runtime exceptions such as [IllegalArgumentException],
   * [IllegalStateException] and `TagNameConflictException` propagate unchanged to the caller.
   */
  protected suspend fun <T> transaction(block: () -> T): T = withContext(dispatcher) {
    store.callInTx(Callable(block))
  }
}
