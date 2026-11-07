package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.Note

/**
 * A note waiting out the undo window. Only one delete is pending at a time; the snackbar shows the
 * latest deleted note and the ViewModel owns the five-second timer.
 */
data class PendingDelete(
  val noteId: Long,
  val displayTitle: String,
)

/** Immutable state rendered by [com.thoughts.app.ui.notes.NotesScreen]. */
data class NotesUiState(
  val notes: List<Note> = emptyList(),
  val isLoading: Boolean = true,
  val isCreating: Boolean = false,
  val pendingDelete: PendingDelete? = null,
)
