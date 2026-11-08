package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.Tag

/**
 * A note waiting out the undo window. Only one delete is pending at a time; the snackbar shows the
 * latest deleted note and the ViewModel owns the five-second timer.
 */
data class PendingDelete(
  val noteId: Long,
  val displayTitle: String,
)

/**
 * Immutable state rendered by [com.thoughts.app.ui.notes.NotesScreen].
 *
 * [notes] holds every active note; [visibleNotes] is the AND-filtered render list. [selectedTagIds]
 * is always the selection intersected with [filterTags], so a stale selection never filters on a tag
 * the user can no longer see.
 */
data class NotesUiState(
  val notes: List<NoteListItem> = emptyList(),
  val visibleNotes: List<NoteListItem> = emptyList(),
  val filterTags: List<Tag> = emptyList(),
  val selectedTagIds: Set<Long> = emptySet(),
  val isLoading: Boolean = true,
  val isCreating: Boolean = false,
  val pendingDelete: PendingDelete? = null,
)
