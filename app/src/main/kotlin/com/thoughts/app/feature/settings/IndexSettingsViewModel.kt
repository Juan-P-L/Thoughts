package com.thoughts.app.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.index.LibraryReindexState
import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

data class IndexCounts(val total: Int = 0, val pending: Int = 0, val indexing: Int = 0, val indexed: Int = 0, val failed: Int = 0)
data class IndexSettingsState(
  val loading: Boolean = true,
  val observationFailed: Boolean = false,
  val counts: IndexCounts = IndexCounts(),
  val lastFullIndexAt: Long? = null,
  val lastIndexedNoteAt: Long? = null,
  val run: LibraryReindexState = LibraryReindexState(),
)

/** Presentation retains only aggregates. Run ownership remains in the application domain port. */
class IndexSettingsViewModel(
  private val notes: NoteRepository,
  private val manifest: IndexManifestRepository,
  private val reindexer: LibraryReindexer,
  private val dispatcher: CoroutineDispatcher = Dispatchers.Default,
) : ViewModel() {
  private val mutableState = MutableStateFlow(IndexSettingsState(run = reindexer.state.value))
  val uiState: StateFlow<IndexSettingsState> = mutableState
  private var observation: Job? = null
  init { retryObservation() }

  fun retryObservation() {
    observation?.cancel()
    mutableState.value = mutableState.value.copy(loading = true, observationFailed = false)
    observation = viewModelScope.launch {
      flow {
        emitAll(combine(notes.observeActive(), manifest.observe()) { active, marker ->
          IndexSettingsState(false, false, counts(active), marker?.lastFullIndexAt, marker?.lastIndexedNoteAt)
        })
      }.catch { error ->
        if (error is CancellationException) throw error
        emit(IndexSettingsState(loading = false, observationFailed = true))
      }.combine(reindexer.state) { observed, run -> observed.copy(run = run) }
        .flowOn(dispatcher).collect { mutableState.value = it }
    }
  }

  fun start(): Boolean = reindexer.start()
  fun cancel() = reindexer.cancel()
  fun isRunning(): Boolean = reindexer.state.value.active

  class Factory(
    private val notes: NoteRepository,
    private val manifest: IndexManifestRepository,
    private val reindexer: LibraryReindexer,
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T = IndexSettingsViewModel(notes, manifest, reindexer) as T
  }
}

internal fun counts(notes: List<Note>): IndexCounts {
  val active = notes.filter { it.deletedAt == null && it.bodyMarkdown.isNotBlank() }
  return IndexCounts(active.size,
    active.count { it.indexState == IndexState.NOT_INDEXED || it.indexState == IndexState.STALE },
    active.count { it.indexState == IndexState.INDEXING || it.indexState == IndexState.CHUNKED },
    active.count { it.indexState == IndexState.INDEXED },
    active.count { it.indexState == IndexState.FAILED },
  )
}
