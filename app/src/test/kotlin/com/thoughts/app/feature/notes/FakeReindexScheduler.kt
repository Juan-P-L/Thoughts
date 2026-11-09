package com.thoughts.app.feature.notes

import com.thoughts.app.domain.index.ReindexScheduler

/** Records scheduling requests so editor tests can assert exactly one call per changed save. */
class FakeReindexScheduler : ReindexScheduler {
  val scheduledNoteIds: MutableList<Long> = mutableListOf()

  override fun schedule(noteId: Long) {
    scheduledNoteIds.add(noteId)
  }
}
