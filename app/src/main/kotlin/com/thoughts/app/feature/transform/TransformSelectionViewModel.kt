package com.thoughts.app.feature.transform

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import com.thoughts.app.feature.notes.buildNoteList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Owns the Transform note picker: the observed active notes, the ephemeral selection and the single
 * preset choice.
 *
 * The ViewModel only reads the repositories and never writes to them. It deliberately ignores the
 * Notes tab's search query and tag filters, so Transform always lists every active note and the two
 * top-level destinations stay independent. The selection is a `Set` of `Note.id`; ids that are no
 * longer listed (soft-deleted or purged elsewhere) are pruned and written back to the source flow,
 * mirroring the stale-tag pruning in `NotesViewModel`.
 */
class TransformSelectionViewModel(
  private val noteRepository: NoteRepository,
  private val tagRepository: TagRepository,
  private val noteTagRepository: NoteTagRepository,
) : ViewModel() {

  private val _uiState = MutableStateFlow(TransformSelectionUiState())
  val uiState: StateFlow<TransformSelectionUiState> = _uiState.asStateFlow()

  private val selectedNoteIds = MutableStateFlow<Set<Long>>(emptySet())
  private val preset = MutableStateFlow(TransformPreset.DEFAULT)

  init {
    viewModelScope.launch {
      combine(
        noteRepository.observeActive(),
        tagRepository.observeAll(),
        noteTagRepository.observeAll(),
        selectedNoteIds,
        preset,
      ) { notes, tags, links, selected, selectedPreset ->
        val content =
          buildNoteList(
            notes = notes,
            tags = tags,
            links = links,
            selectedTagIds = emptySet(),
            query = "",
          )
        val listedIds = content.items.mapTo(HashSet()) { item -> item.note.id }
        TransformSelectionUiState(
          notes = content.items,
          selectedNoteIds = selected.filterTo(HashSet()) { id -> id in listedIds },
          preset = selectedPreset,
          isLoading = false,
        )
      }
        .distinctUntilChanged()
        .collect { state ->
          // Persisting the effective selection prevents a pruned id from leaking into a later
          // handoff if the same note id ever reappears (for example after an import).
          if (state.selectedNoteIds != selectedNoteIds.value) {
            selectedNoteIds.value = state.selectedNoteIds
          }
          _uiState.value = state
        }
    }
  }

  /** Toggles one listed note. Ids that are not currently listed are ignored. */
  fun toggleNote(noteId: Long) {
    if (_uiState.value.notes.none { item -> item.note.id == noteId }) return
    selectedNoteIds.update { selected ->
      if (noteId in selected) selected - noteId else selected + noteId
    }
  }

  /** Selects every note currently rendered. Notes that arrive later stay unselected. */
  fun selectAll() {
    selectedNoteIds.value = _uiState.value.notes.mapTo(HashSet()) { item -> item.note.id }
  }

  /** Clears the entire selection, including ids that are not currently rendered. */
  fun deselectAll() {
    selectedNoteIds.value = emptySet()
  }

  /** Replaces the single preset choice. Tapping the selected preset keeps it selected. */
  fun selectPreset(preset: TransformPreset) {
    this.preset.value = preset
  }

  /**
   * Builds the prompt handoff in rendered list order, or `null` when nothing is selected. Called by
   * the route so a deletion race can never push an empty handoff.
   */
  fun handoff(): TransformHandoff? {
    val state = _uiState.value
    val ids = state.notes.map { item -> item.note.id }.filter { id -> id in state.selectedNoteIds }
    if (ids.isEmpty()) return null
    return TransformHandoff(sourceNoteIds = ids, presetId = state.preset.id)
  }

  class Factory(
    private val noteRepository: NoteRepository,
    private val tagRepository: TagRepository,
    private val noteTagRepository: NoteTagRepository,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      TransformSelectionViewModel(noteRepository, tagRepository, noteTagRepository) as T
  }
}
