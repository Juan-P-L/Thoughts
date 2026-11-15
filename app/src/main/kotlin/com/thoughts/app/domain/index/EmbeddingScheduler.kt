package com.thoughts.app.domain.index

/**
 * Requests embedding work. The port keeps `domain` free of WorkManager and coroutine types.
 *
 * Both methods are asynchronous and never block or throw into the caller: scheduling happens after a
 * save or after a model install, where an editor must never be interrupted by a background-work
 * failure. Duplicate requests may be coalesced by the implementation.
 */
interface EmbeddingScheduler {
  /**
   * Schedules embedding for one note. A newer request for the same note must supersede the previous
   * one, because the newer chunk set is the only useful input.
   */
  fun embedNote(noteId: Long)

  /**
   * Schedules one bounded backlog pass over notes that are already chunked but not embedded. Used
   * after the embedding pack installs so notes chunked while the pack was missing still get vectors.
   */
  fun embedPending()
}
