package com.thoughts.app.feature.notes

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Loads one note and autosaves edits after a debounce.
 *
 * Saves are single-flight behind a [Mutex]. An edit that arrives while a save is running leaves the
 * status [SaveStatus.UNSAVED] and schedules another debounce instead of being dropped. Process death
 * during the debounce can lose the most recent keystrokes; that limit is documented in
 * `docs/risks-and-open-questions.md`.
 */
class NoteEditorViewModel(
  private val noteId: Long,
  private val repository: NoteRepository,
  private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
  val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

  private var note: Note? = null
  private var debounceJob: Job? = null
  private val saveMutex = Mutex()

  init {
    viewModelScope.launch {
      val loaded = repository.get(noteId)
      if (loaded == null) {
        _uiState.update { it.copy(isLoading = false, isMissing = true) }
      } else {
        note = loaded
        _uiState.update {
          it.copy(
            isLoading = false,
            isMissing = false,
            title = TextFieldValue(loaded.title),
            body = TextFieldValue(loaded.bodyMarkdown),
          )
        }
      }
    }
  }

  fun onTitleChange(value: TextFieldValue) {
    _uiState.update { it.copy(title = value, saveStatus = SaveStatus.UNSAVED) }
    scheduleSave()
  }

  fun onBodyChange(value: TextFieldValue) {
    _uiState.update { it.copy(body = value, saveStatus = SaveStatus.UNSAVED) }
    scheduleSave()
  }

  fun setPreview(isPreview: Boolean) {
    _uiState.update { it.copy(isPreview = isPreview) }
  }

  /** Saves pending edits without waiting; used for the lifecycle ON_STOP flush. */
  fun flush() {
    debounceJob?.cancel()
    debounceJob = null
    viewModelScope.launch { saveNow() }
  }

  /** Saves pending edits, then runs [onFlushed] so the editor can pop without losing the change. */
  fun flushThen(onFlushed: () -> Unit) {
    debounceJob?.cancel()
    debounceJob = null
    viewModelScope.launch {
      try {
        saveNow()
      } finally {
        onFlushed()
      }
    }
  }

  private fun scheduleSave() {
    debounceJob?.cancel()
    debounceJob = viewModelScope.launch {
      delay(AUTOSAVE_DEBOUNCE_MS)
      saveNow()
    }
  }

  private suspend fun saveNow() {
    saveMutex.withLock {
      val current = _uiState.value
      if (current.isLoading || current.isMissing) return
      val base = note ?: return

      val title = current.title.text
      val body = current.body.text
      if (title == base.title && body == base.bodyMarkdown) {
        _uiState.update { it.copy(saveStatus = SaveStatus.SAVED) }
        return
      }

      _uiState.update { it.copy(saveStatus = SaveStatus.SAVING) }
      val savedAt = clock()
      val update = base.copy(
        title = title,
        bodyMarkdown = body,
        updatedAt = savedAt,
        indexState = if (body.isBlank()) IndexState.NOT_INDEXED else IndexState.STALE,
      )

      try {
        note = repository.update(update)
        val latest = _uiState.value
        if (latest.title.text == title && latest.body.text == body) {
          _uiState.update { it.copy(saveStatus = SaveStatus.SAVED, lastSavedAt = savedAt) }
        } else {
          // Edits landed while the save was in flight: keep them unsaved and debounce again.
          _uiState.update { it.copy(saveStatus = SaveStatus.UNSAVED) }
          scheduleSave()
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        _uiState.update { it.copy(saveStatus = SaveStatus.ERROR) }
      }
    }
  }

  class Factory(
    private val noteId: Long,
    private val repository: NoteRepository,
    private val clock: () -> Long = System::currentTimeMillis,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      NoteEditorViewModel(noteId, repository, clock) as T
  }

  companion object {
    const val AUTOSAVE_DEBOUNCE_MS = 500L
  }
}
