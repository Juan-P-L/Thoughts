package com.thoughts.app.settings

import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.domain.index.LibraryReindexState
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.index.ReindexFailure
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Model-free, explicitly injected by the non-exported debug host only. */
object DeviceLibraryReindexer : LibraryReindexer {
  private val mutable = MutableStateFlow(LibraryReindexState())
  override val state: StateFlow<LibraryReindexState> = mutable
  var starts = 0
    private set
  var total = 3
  fun reset() { mutable.value = LibraryReindexState(); starts = 0; total = 3 }
  override fun start(): Boolean {
    if (mutable.value.active) return false
    starts++
    mutable.value = LibraryReindexState(phase = ReindexPhase.RUNNING, total = total)
    return true
  }
  override fun cancel() { mutable.value = mutable.value.copy(phase = ReindexPhase.CANCELLED) }
  fun completed() { mutable.value = LibraryReindexState(phase = ReindexPhase.COMPLETED, total = total, processed = total, indexed = total) }
  fun failed() { mutable.value = mutable.value.copy(phase = ReindexPhase.FAILED, failure = ReindexFailure.OPERATION_FAILED) }
}
