package com.thoughts.app.feature.notes

import androidx.compose.ui.text.input.TextFieldValue
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class NoteEditorViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val repository = FakeNoteRepository()
  private var now = 20_000L

  private fun newViewModel(noteId: Long) =
    NoteEditorViewModel(noteId = noteId, repository = repository, clock = { now })

  @Test
  fun loadsTheNoteIntoTheFields() = runTest {
    val note = repository.create(note(title = "Existing", body = "# Hello"))
    val viewModel = newViewModel(note.id)

    advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertFalse(viewModel.uiState.value.isMissing)
    assertEquals("Existing", viewModel.uiState.value.title.text)
    assertEquals("# Hello", viewModel.uiState.value.body.text)
  }

  @Test
  fun missingNoteSetsTheMissingState() = runTest {
    val viewModel = newViewModel(noteId = 999)

    advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertTrue(viewModel.uiState.value.isMissing)
  }

  @Test
  fun autosaveRunsOnceAfterTheDebounceAndMarksTheNoteStale() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    now = 50_000
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onTitleChange(TextFieldValue("New title"))
    viewModel.onBodyChange(TextFieldValue("# Heading\n\nBody"))
    runCurrent()

    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS - 1)
    runCurrent()
    assertEquals("Original", repository.get(note.id)?.title)
    assertEquals(SaveStatus.UNSAVED, viewModel.uiState.value.saveStatus)

    advanceTimeBy(2)
    runCurrent()
    advanceUntilIdle()

    val saved = repository.get(note.id)!!
    assertEquals("New title", saved.title)
    assertEquals("# Heading\n\nBody", saved.bodyMarkdown)
    assertEquals(50_000L, saved.updatedAt)
    assertEquals(IndexState.STALE, saved.indexState)
    assertEquals(SaveStatus.SAVED, viewModel.uiState.value.saveStatus)
    assertEquals(50_000L, viewModel.uiState.value.lastSavedAt)
  }

  @Test
  fun blankBodyResetsTheIndexStateToNotIndexed() = runTest {
    val note = repository.create(note(title = "Original", body = "Some body"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onBodyChange(TextFieldValue("   "))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    advanceUntilIdle()

    assertEquals(IndexState.NOT_INDEXED, repository.get(note.id)?.indexState)
  }

  @Test
  fun flushThenSavesImmediatelyAndInvokesTheCallback() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    var flushed = false
    viewModel.onTitleChange(TextFieldValue("Flushed"))
    viewModel.flushThen { flushed = true }
    advanceUntilIdle()

    assertTrue(flushed)
    assertEquals("Flushed", repository.get(note.id)?.title)
    assertEquals(SaveStatus.SAVED, viewModel.uiState.value.saveStatus)
  }

  @Test
  fun editsDuringASaveStayUnsavedAndScheduleAnotherSave() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    val gate = CompletableDeferred<Unit>()
    repository.updateGate = gate

    viewModel.onTitleChange(TextFieldValue("First"))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    assertEquals(SaveStatus.SAVING, viewModel.uiState.value.saveStatus)

    viewModel.onTitleChange(TextFieldValue("Second"))
    assertEquals(SaveStatus.UNSAVED, viewModel.uiState.value.saveStatus)

    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals("Second", repository.get(note.id)?.title)
    assertEquals(SaveStatus.SAVED, viewModel.uiState.value.saveStatus)
  }

  @Test
  fun updateFailureSetsTheErrorStatusAndKeepsTheText() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()
    repository.failUpdates = true

    viewModel.onTitleChange(TextFieldValue("Not saved"))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    advanceUntilIdle()

    assertEquals(SaveStatus.ERROR, viewModel.uiState.value.saveStatus)
    assertEquals("Not saved", viewModel.uiState.value.title.text)
    assertEquals("Original", repository.get(note.id)?.title)
  }

  @Test
  fun setPreviewTogglesThePreviewFlag() = runTest {
    val note = repository.create(note(title = "Preview"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.setPreview(true)
    assertTrue(viewModel.uiState.value.isPreview)

    viewModel.setPreview(false)
    assertFalse(viewModel.uiState.value.isPreview)
    assertNull(viewModel.uiState.value.lastSavedAt)
  }

  private fun note(title: String, body: String = "body"): Note =
    Note(
      title = title,
      bodyMarkdown = body,
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = 1_000,
      indexState = IndexState.NOT_INDEXED,
    )
}
