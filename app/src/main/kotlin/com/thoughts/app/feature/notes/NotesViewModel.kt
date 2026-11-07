package com.thoughts.app.feature.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the Notes list, note creation and the session-scoped delete/undo window.
 *
 * The repository is the single writer; this ViewModel only reacts to its observation surface. Delete
 * undo is deliberately session-scoped: a pending delete expires when the process dies, and
 * [NoteRepository.purgeDeletedBefore] finalizes those leftovers on the next start.
 */
class NotesViewModel(
  private val repository: NoteRepository,
  private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NotesUiState())
  val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

  private var purgeJob: Job? = null

  init {
    viewModelScope.launch {
      repository.observeActive().collect { notes ->
        _uiState.update { state -> state.copy(notes = notes, isLoading = false) }
      }
    }
    // Any soft-deleted row visible at this point belongs to a previous process: a live undo window
    // keeps this ViewModel alive, so it cannot be one of ours.
    viewModelScope.launch {
      repository.purgeDeletedBefore(Long.MAX_VALUE)
    }
  }

  /** Creates an empty note and reports its id so the caller can open the typed editor route. */
  fun createNote(onCreated: (Long) -> Unit) {
    if (_uiState.value.isCreating) return
    _uiState.update { it.copy(isCreating = true) }
    viewModelScope.launch {
      try {
        val now = nowMillis()
        val created = repository.create(
          Note(
            title = "",
            bodyMarkdown = "",
            origin = NoteOrigin.USER,
            createdAt = now,
            updatedAt = now,
            indexState = IndexState.NOT_INDEXED,
          ),
        )
        _uiState.update { it.copy(isCreating = false) }
        onCreated(created.id)
      } catch (_: Exception) {
        _uiState.update { it.copy(isCreating = false) }
      }
    }
  }

  /** Soft-deletes [noteId] and arms the five-second undo window. */
  fun deleteNote(noteId: Long) {
    val displayTitle = _uiState.value.notes.firstOrNull { it.id == noteId }?.title.orEmpty()
    viewModelScope.launch {
      // Only one undo window exists; an earlier pending delete is finalized first.
      commitPendingDeleteInternal()
      if (!repository.softDelete(noteId, nowMillis())) return@launch

      _uiState.update { state ->
        state.copy(pendingDelete = PendingDelete(noteId = noteId, displayTitle = displayTitle))
      }
      purgeJob?.cancel()
      purgeJob = viewModelScope.launch {
        delay(UNDO_DELETE_WINDOW_MS)
        repository.purge(noteId)
        _uiState.update { state ->
          if (state.pendingDelete?.noteId == noteId) state.copy(pendingDelete = null) else state
        }
      }
    }
  }

  /** Restores the pending note and closes the snackbar without purging it. */
  fun undoDelete() {
    val pending = _uiState.value.pendingDelete ?: return
    purgeJob?.cancel()
    purgeJob = null
    viewModelScope.launch {
      repository.restore(pending.noteId)
      _uiState.update { state ->
        if (state.pendingDelete?.noteId == pending.noteId) state.copy(pendingDelete = null) else state
      }
    }
  }

  /** Commits the pending delete immediately (snackbar dismissed or timed out). */
  fun commitPendingDelete() {
    viewModelScope.launch { commitPendingDeleteInternal() }
  }

  private suspend fun commitPendingDeleteInternal() {
    val pending = _uiState.value.pendingDelete ?: return
    purgeJob?.cancel()
    purgeJob = null
    repository.purge(pending.noteId)
    _uiState.update { state ->
      if (state.pendingDelete?.noteId == pending.noteId) state.copy(pendingDelete = null) else state
    }
  }

  class Factory(
    private val repository: NoteRepository,
    private val nowMillis: () -> Long = System::currentTimeMillis,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      NotesViewModel(repository, nowMillis) as T
  }

  companion object {
    const val UNDO_DELETE_WINDOW_MS = 5_000L
  }
}
