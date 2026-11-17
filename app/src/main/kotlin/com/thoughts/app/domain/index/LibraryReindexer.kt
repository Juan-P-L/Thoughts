package com.thoughts.app.domain.index

import kotlinx.coroutines.flow.StateFlow

enum class ReindexPhase { IDLE, PREPARING, RUNNING, CANCELLING, CANCELLED, COMPLETED, NO_WORK, FAILED }
enum class ReindexFailure { SETUP_REQUIRED, OPERATION_FAILED }

/** Counts are terminal outcomes in one fixed snapshot, never queued requests. */
data class LibraryReindexState(
  val phase: ReindexPhase = ReindexPhase.IDLE,
  val total: Int = 0,
  val processed: Int = 0,
  val indexed: Int = 0,
  val failed: Int = 0,
  val superseded: Int = 0,
  val failure: ReindexFailure? = null,
) {
  val active: Boolean get() = phase in setOf(ReindexPhase.PREPARING, ReindexPhase.RUNNING, ReindexPhase.CANCELLING)
}

/** Application-owned work; observing or disposing a screen never starts/stops inference. */
interface LibraryReindexer {
  val state: StateFlow<LibraryReindexState>
  fun start(): Boolean
  fun cancel()
}
