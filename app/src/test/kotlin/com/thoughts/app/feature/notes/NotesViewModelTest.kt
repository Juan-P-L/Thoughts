package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NotesViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val repository = FakeNoteRepository()
  private var now = 10_000L

  private fun newViewModel() = NotesViewModel(repository, nowMillis = { now })

  @Test
  fun loadsTheObservedNotesAndStopsLoading() = runTest {
    repository.create(note(title = "Older", updatedAt = 1_000))
    repository.create(note(title = "Newer", updatedAt = 2_000))

    val viewModel = newViewModel()
    advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listOf("Newer", "Older"), viewModel.uiState.value.notes.map { it.title })
  }

  @Test
  fun createNoteStoresAnEmptyNoteAndReportsItsId() = runTest {
    var opened: Long? = null
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.createNote(onCreated = { opened = it })
    advanceUntilIdle()

    val created = repository.get(requireNotNull(opened))
    assertNotNull(created)
    assertEquals("", created!!.title)
    assertEquals("", created.bodyMarkdown)
    assertEquals(IndexState.NOT_INDEXED, created.indexState)
    assertEquals(now, created.createdAt)
    assertFalse(viewModel.uiState.value.isCreating)
    assertEquals(listOf(created.id), viewModel.uiState.value.notes.map { it.id })
  }

  @Test
  fun deleteHidesTheNoteAndUndoRestoresIt() = runTest {
    val note = repository.create(note(title = "Undo me"))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.deleteNote(note.id)
    runCurrent()

    assertTrue(viewModel.uiState.value.notes.isEmpty())
    assertNotNull(viewModel.uiState.value.pendingDelete)

    viewModel.undoDelete()
    runCurrent()

    assertEquals(listOf(note.id), viewModel.uiState.value.notes.map { it.id })
    assertNull(viewModel.uiState.value.pendingDelete)
    assertNotNull(repository.get(note.id))
  }

  @Test
  fun deleteExpiresAfterTheUndoWindowAndPurgesTheRow() = runTest {
    val note = repository.create(note(title = "Expire"))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.deleteNote(note.id)
    runCurrent()
    assertNotNull(repository.get(note.id))

    advanceTimeBy(NotesViewModel.UNDO_DELETE_WINDOW_MS + 1)
    runCurrent()

    assertNull(repository.get(note.id))
    assertNull(viewModel.uiState.value.pendingDelete)
  }

  @Test
  fun dismissingTheSnackbarCommitsTheDeleteImmediately() = runTest {
    val note = repository.create(note(title = "Dismiss"))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.deleteNote(note.id)
    runCurrent()

    viewModel.commitPendingDelete()
    runCurrent()

    assertNull(repository.get(note.id))
    assertNull(viewModel.uiState.value.pendingDelete)
  }

  @Test
  fun deletingAnotherNoteFinalizesThePreviousUndoWindow() = runTest {
    val first = repository.create(note(title = "First", updatedAt = 1_000))
    val second = repository.create(note(title = "Second", updatedAt = 2_000))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.deleteNote(first.id)
    runCurrent()
    viewModel.deleteNote(second.id)
    runCurrent()

    assertNull(repository.get(first.id))
    assertNotNull(repository.get(second.id))
    assertEquals(second.id, viewModel.uiState.value.pendingDelete?.noteId)
  }

  @Test
  fun initFinalizesSoftDeletedRowsLeftByAPreviousSession() = runTest {
    val leftover = repository.create(note(title = "Leftover"))
    repository.softDelete(leftover.id, deletedAt = 1_000)

    newViewModel()
    advanceUntilIdle()

    assertNull(repository.get(leftover.id))
  }

  @Test
  fun newNoteUsesTheCurrentClockForBothTimestamps() = runTest {
    now = 42_000
    var opened: Long? = null
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.createNote { opened = it }
    advanceUntilIdle()

    val created = repository.get(requireNotNull(opened))!!
    assertEquals(42_000, created.createdAt)
    assertEquals(42_000, created.updatedAt)
  }

  private fun note(title: String, updatedAt: Long = 1_000): Note =
    Note(
      title = title,
      bodyMarkdown = "body",
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = updatedAt,
      indexState = IndexState.NOT_INDEXED,
    )
}
