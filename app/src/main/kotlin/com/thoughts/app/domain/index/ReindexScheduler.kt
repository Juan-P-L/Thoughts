package com.thoughts.app.domain.index

/**
 * Requests indexing work for one note.
 *
 * The editor calls this after a successful content save. Implementations are asynchronous and
 * idempotent: duplicate requests for the same note may be coalesced, and a request never blocks the
 * caller or throws into it. The port keeps `domain` free of coroutine-scope and WorkManager types.
 */
interface ReindexScheduler {
  fun schedule(noteId: Long)
}
