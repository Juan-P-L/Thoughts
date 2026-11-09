package com.thoughts.app.feature.notes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the Notes list, the session-scoped tag filter selection and Home search query, note creation
 * and the session-scoped delete/undo window.
 *
 * The repositories are the single writers; this ViewModel only reacts to their observation
 * surfaces. The tag selection and search query are session-scoped ViewModel state: they survive tab
 * switches, editor push/pop and activity recreation because the Notes `NavEntry` owns this ViewModel,
 * but a process restart starts unfiltered and with an empty query. Search never writes to storage.
 */
class NotesViewModel(
  private val repository: NoteRepository,
  private val tagRepository: TagRepository,
  private val noteTagRepository: NoteTagRepository,
  private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NotesUiState())
  val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

  private val selectedTagIds = MutableStateFlow<Set<Long>>(emptySet())
  private val searchQuery = MutableStateFlow("")
  private var purgeJob: Job? = null

  init {
    viewModelScope.launch {
      combine(
        repository.observeActive(),
        tagRepository.observeAll(),
        noteTagRepository.observeAll(),
        selectedTagIds,
        searchQuery,
      ) { notes, tags, links, selected, query ->
        buildNoteList(
          notes = notes,
          tags = tags,
          links = links,
          selectedTagIds = selected,
          query = query,
        )
      }
        .distinctUntilChanged()
        .collect { content ->
          // The builder prunes ids that are no longer in use. Persisting the effective selection in
          // the source flow prevents a removed tag from silently reappearing later.
          if (content.effectiveSelectedTagIds != selectedTagIds.value) {
            selectedTagIds.value = content.effectiveSelectedTagIds
          }
          _uiState.update { state ->
            state.copy(
              notes = content.items,
              visibleNotes = content.visibleItems,
              filterTags = content.filterTags,
              selectedTagIds = content.effectiveSelectedTagIds,
              searchQuery = content.searchQuery,
              hasSearchTerms = content.hasSearchTerms,
              isLoading = false,
            )
          }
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
    // A new note is untagged, so an active filter would hide it on return. Clear filters first.
    selectedTagIds.value = emptySet()
    searchQuery.value = ""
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

  /** Adds or removes one tag from the AND filter. Ids that are not offered are ignored. */
  fun toggleTagFilter(tagId: Long) {
    if (_uiState.value.filterTags.none { tag -> tag.id == tagId }) return
    selectedTagIds.update { selected ->
      if (tagId in selected) selected - tagId else selected + tagId
    }
  }

  /** Clears every selected tag so all active notes are visible again. */
  fun clearTagFilters() {
    selectedTagIds.value = emptySet()
  }

  /** Updates the session-scoped Home query without writing to storage. */
  fun setSearchQuery(query: String) {
    searchQuery.value = query
  }

  /** Soft-deletes [noteId] and arms the five-second undo window. */
  fun deleteNote(noteId: Long) {
    val displayTitle = _uiState.value.notes.firstOrNull { it.note.id == noteId }?.note?.title.orEmpty()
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
    private val tagRepository: TagRepository,
    private val noteTagRepository: NoteTagRepository,
    private val nowMillis: () -> Long = System::currentTimeMillis,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      NotesViewModel(repository, tagRepository, noteTagRepository, nowMillis) as T
  }

  companion object {
    const val UNDO_DELETE_WINDOW_MS = 5_000L
  }
}
