package com.thoughts.app.ai.work

/** Stable WorkManager names and input keys for the embedding stage. */
object EmbeddingWorkNames {
  /** Input key carrying the note id; absent means a backlog pass. */
  const val KEY_NOTE_ID = "noteId"

  /** Unique name of the one bounded backlog pass. */
  const val BACKLOG = "embed-backlog"

  /** Unique name of the single-note pass. `REPLACE` makes a newer chunk set supersede an older run. */
  fun forNote(noteId: Long): String = "embed-note-$noteId"
}
