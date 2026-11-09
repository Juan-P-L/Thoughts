package com.thoughts.app.ui.notes

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.notes.NotesViewModel

/** Stateful wrapper for the Notes list. Keeps [NotesScreen] stateless. */
@Composable
fun NotesRoute(
  viewModel: NotesViewModel,
  onOpenSettings: () -> Unit,
  onOpenNote: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  NotesScreen(
    state = state,
    onOpenSettings = onOpenSettings,
    onCreateNote = { viewModel.createNote(onCreated = onOpenNote) },
    onOpenNote = onOpenNote,
    onDeleteNote = viewModel::deleteNote,
    onToggleTagFilter = viewModel::toggleTagFilter,
    onClearTagFilters = viewModel::clearTagFilters,
    onSearchQueryChange = viewModel::setSearchQuery,
    onUndoDelete = viewModel::undoDelete,
    onPendingDeleteDismissed = viewModel::commitPendingDelete,
    modifier = modifier,
  )
}
