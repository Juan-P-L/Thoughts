package com.thoughts.app.feature.notes

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.index.ReindexScheduler
import com.thoughts.app.domain.model.normalizeTagName
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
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
 * Loads one note, autosaves edits after a debounce, and edits the note's tags.
 *
 * Saves are single-flight behind a [Mutex]. An edit that arrives while a save is running leaves the
 * status [SaveStatus.UNSAVED] and schedules another debounce instead of being dropped. Tag writes
 * are serialized behind a second [Mutex] and never touch the note row: tag edits are metadata edits,
 * so `updatedAt`, `indexState` and the list order stay unchanged. Back/ON_STOP flushes wait for both
 * mutexes so a just-added tag is not cancelled by leaving the editor.
 *
 * A successful content save calls [ReindexScheduler.schedule] exactly once for the note. No-op saves
 * (unchanged text) and failed saves do not schedule anything.
 */
class NoteEditorViewModel(
  private val noteId: Long,
  private val repository: NoteRepository,
  private val tagRepository: TagRepository,
  private val noteTagRepository: NoteTagRepository,
  private val reindexScheduler: ReindexScheduler,
  private val clock: () -> Long = System::currentTimeMillis,
) : ViewModel() {

  private val _uiState = MutableStateFlow(NoteEditorUiState(noteId = noteId))
  val uiState: StateFlow<NoteEditorUiState> = _uiState.asStateFlow()

  private var note: Note? = null
  private var debounceJob: Job? = null
  private val saveMutex = Mutex()
  private val tagMutex = Mutex()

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
        val tags =
          try {
            noteTagRepository.tagsForNote(noteId)
          } catch (_: Exception) {
            emptyList()
          }
        _uiState.update { it.copy(tags = tags.sortedWith(TAG_DISPLAY_ORDER)) }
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

  fun onTagInputChange(value: String) {
    _uiState.update { it.copy(tagInput = value, tagError = false) }
  }

  /**
   * Resolves the typed name case-insensitively through the repository and attaches it to the note.
   * Blank input is ignored but cleared. A failed write keeps the input for a retry and never leaves
   * a chip that is not persisted.
   */
  fun submitTag() {
    val current = _uiState.value
    if (current.isTagBusy || current.isLoading || current.isMissing) return
    val trimmed = current.tagInput.trim()
    if (trimmed.isEmpty()) {
      _uiState.update { it.copy(tagInput = "", tagError = false) }
      return
    }

    _uiState.update { it.copy(isTagBusy = true) }
    viewModelScope.launch {
      try {
        tagMutex.withLock {
          val now = clock()
          val tag = tagRepository.getOrCreate(trimmed, now)
          noteTagRepository.add(noteId = noteId, tagId = tag.id, createdAt = now)
          _uiState.update { state ->
            state.copy(
              tags = (state.tags + tag).distinctBy { it.id }.sortedWith(TAG_DISPLAY_ORDER),
              tagInput = "",
              isTagBusy = false,
              tagError = false,
            )
          }
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        _uiState.update { it.copy(isTagBusy = false, tagError = true) }
      }
    }
  }

  /** Detaches one tag from the note; the tag row itself is kept. */
  fun removeTag(tagId: Long) {
    val current = _uiState.value
    if (current.isTagBusy || current.isLoading || current.isMissing) return

    _uiState.update { it.copy(isTagBusy = true, tagError = false) }
    viewModelScope.launch {
      try {
        tagMutex.withLock {
          noteTagRepository.remove(noteId = noteId, tagId = tagId)
          _uiState.update { state ->
            state.copy(
              tags = state.tags.filterNot { tag -> tag.id == tagId },
              isTagBusy = false,
              tagError = false,
            )
          }
        }
      } catch (cancellation: CancellationException) {
        throw cancellation
      } catch (_: Exception) {
        _uiState.update { it.copy(isTagBusy = false, tagError = true) }
      }
    }
  }

  /** Saves pending edits without waiting; used for the lifecycle ON_STOP flush. */
  fun flush() {
    debounceJob?.cancel()
    debounceJob = null
    viewModelScope.launch {
      saveNow()
      tagMutex.withLock { }
    }
  }

  /**
   * Saves pending edits and waits for an in-flight tag write, then runs [onFlushed] so the editor can
   * pop without losing either change.
   */
  fun flushThen(onFlushed: () -> Unit) {
    debounceJob?.cancel()
    debounceJob = null
    viewModelScope.launch {
      try {
        saveNow()
        tagMutex.withLock { }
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
        reindexScheduler.schedule(noteId)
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
    private val tagRepository: TagRepository,
    private val noteTagRepository: NoteTagRepository,
    private val reindexScheduler: ReindexScheduler,
    private val clock: () -> Long = System::currentTimeMillis,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      NoteEditorViewModel(
        noteId,
        repository,
        tagRepository,
        noteTagRepository,
        reindexScheduler,
        clock,
      ) as T
  }

  companion object {
    const val AUTOSAVE_DEBOUNCE_MS = 500L
  }
}

private val TAG_DISPLAY_ORDER: Comparator<Tag> =
  compareBy<Tag> { tag -> normalizeTagName(tag.name) }.thenBy { tag -> tag.id }
