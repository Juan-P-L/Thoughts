package com.thoughts.app.feature.settings

import androidx.lifecycle.ViewModelStore
import com.thoughts.app.ai.indexing.FakeIndexManifestRepository
import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.domain.index.LibraryReindexState
import com.thoughts.app.domain.index.ReindexPhase
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.feature.notes.FakeNoteRepository
import com.thoughts.app.feature.notes.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IndexSettingsViewModelTest {
  @get:Rule val main = MainDispatcherRule()
  private val notes = FakeNoteRepository()
  private val manifest = FakeIndexManifestRepository()
  private val run = FakeRun()
  private fun vm(repository: NoteRepository = notes) = IndexSettingsViewModel(repository, manifest, run, main.testDispatcher)
  private suspend fun seed(state: IndexState, body: String = "Content") = notes.create(Note(title = "Private", bodyMarkdown = body, origin = NoteOrigin.USER, createdAt = 1, updatedAt = 1, indexState = state))

  @Test fun countsAllActiveNonblankStatesAndDoesNotTreatMarkerAsCoverage() = runTest {
    IndexState.entries.forEach { seed(it) }
    seed(IndexState.NOT_INDEXED, "  ")
    val deleted = seed(IndexState.INDEXED); notes.softDelete(deleted.id, 2)
    manifest.upsert(IndexManifest("pin", 1, 1, 1, 4, 5))
    val model = vm(); advanceUntilIdle()
    assertEquals(IndexCounts(6, 2, 2, 1, 1), model.uiState.value.counts)
    assertEquals(4L, model.uiState.value.lastFullIndexAt)
    assertEquals(5L, model.uiState.value.lastIndexedNoteAt)
    assertEquals(0, run.starts)
    manifest.upsert(IndexManifest("pin", 1, 1, 1, 8, 9)); advanceUntilIdle()
    assertEquals(8L, model.uiState.value.lastFullIndexAt)
    assertFalse(model.uiState.value.loading)
  }

  @Test fun observationFailureIsRetryableAndRunStillObservable() = runTest {
    var fail = true
    val broken = object : NoteRepository by notes {
      override fun observeActive(): Flow<List<Note>> = flow {
        if (fail) error("private content must not appear in state")
        emit(notes.listActive())
      }
    }
    val model = vm(broken); advanceUntilIdle()
    assertTrue(model.uiState.value.observationFailed)
    run.state.value = LibraryReindexState(ReindexPhase.RUNNING, total = 3)
    advanceUntilIdle(); assertTrue(model.uiState.value.run.active)
    fail = false; seed(IndexState.FAILED); model.retryObservation(); advanceUntilIdle()
    assertFalse(model.uiState.value.observationFailed)
    assertEquals(1, model.uiState.value.counts.failed)
    assertTrue(model.uiState.value.run.active)
  }

  @Test fun clearingScreenDoesNotCancelApplicationRunAndNewScreenResubscribes() = runTest {
    val model = vm(); advanceUntilIdle()
    val store = ViewModelStore(); store.put("index", model)
    assertTrue(model.start()); advanceUntilIdle()
    store.clear(); assertEquals(0, run.cancels)
    val returned = vm(); advanceUntilIdle()
    assertTrue(returned.uiState.value.run.active)
    returned.cancel(); advanceUntilIdle()
    assertEquals(ReindexPhase.CANCELLED, returned.uiState.value.run.phase)
  }

  @Test fun nullManifestAndEmptyLibraryRemainExplicitlyEmpty() = runTest {
    val model = vm(); advanceUntilIdle()
    assertEquals(IndexCounts(), model.uiState.value.counts)
    assertNull(model.uiState.value.lastFullIndexAt)
    assertNull(model.uiState.value.lastIndexedNoteAt)
  }

  private class FakeRun : LibraryReindexer {
    override val state = MutableStateFlow(LibraryReindexState())
    var starts = 0; var cancels = 0
    override fun start(): Boolean {
      if (state.value.active) return false
      starts++; state.value = LibraryReindexState(ReindexPhase.RUNNING); return true
    }
    override fun cancel() { cancels++; state.value = LibraryReindexState(ReindexPhase.CANCELLED) }
  }
}
