package com.thoughts.app.feature.notes

import androidx.compose.ui.text.input.TextFieldValue
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import kotlinx.coroutines.CompletableDeferred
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
class NoteEditorViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val repository = FakeNoteRepository()
  private val tagRepository = FakeTagRepository()
  private val noteTagRepository = FakeNoteTagRepository(tagRepository)
  private val reindexScheduler = FakeReindexScheduler()
  private var now = 20_000L

  private fun newViewModel(noteId: Long) =
    NoteEditorViewModel(
      noteId = noteId,
      repository = repository,
      tagRepository = tagRepository,
      noteTagRepository = noteTagRepository,
      reindexScheduler = reindexScheduler,
      clock = { now },
    )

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
    assertTrue(viewModel.uiState.value.tags.isEmpty())
  }

  @Test
  fun loadsTheNotesTagsInNormalizedNameOrder() = runTest {
    val note = repository.create(note(title = "Existing"))
    val zeta = tagRepository.create(tag("Zeta"))
    val alpha = tagRepository.create(tag("alpha"))
    noteTagRepository.add(note.id, zeta.id, 1_000)
    noteTagRepository.add(note.id, alpha.id, 1_000)

    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    assertEquals(listOf("alpha", "Zeta"), viewModel.uiState.value.tags.map { it.name })
  }

  @Test
  fun submitTagTrimsAndResolvesCaseInsensitively() = runTest {
    val note = repository.create(note(title = "Existing"))
    val existing = tagRepository.create(tag("Work"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()
    val before = repository.get(note.id)!!

    viewModel.onTagInputChange(" work ")
    viewModel.submitTag()
    advanceUntilIdle()

    val after = repository.get(note.id)!!
    assertEquals(before.updatedAt, after.updatedAt)
    assertEquals(before.indexState, after.indexState)
    assertEquals(1, viewModel.uiState.value.tags.size)
    assertEquals(existing.id, viewModel.uiState.value.tags.single().id)
    assertEquals("Work", viewModel.uiState.value.tags.single().name)
    assertEquals("", viewModel.uiState.value.tagInput)
    assertFalse(viewModel.uiState.value.isTagBusy)
    assertFalse(viewModel.uiState.value.tagError)
    assertEquals(1, tagRepository.listAll().size)
    assertEquals(listOf(existing.id), noteTagRepository.tagsForNote(note.id).map { it.id })
  }

  @Test
  fun submittingTheSameTagAgainKeepsOneChip() = runTest {
    val note = repository.create(note(title = "Existing"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onTagInputChange("Work")
    viewModel.submitTag()
    advanceUntilIdle()
    viewModel.onTagInputChange("work")
    viewModel.submitTag()
    advanceUntilIdle()

    assertEquals(1, viewModel.uiState.value.tags.size)
    assertEquals(1, tagRepository.listAll().size)
    assertEquals(1, noteTagRepository.tagsForNote(note.id).size)
  }

  @Test
  fun blankSubmissionClearsTheInputAndAddsNothing() = runTest {
    val note = repository.create(note(title = "Existing"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onTagInputChange("   ")
    viewModel.submitTag()
    advanceUntilIdle()

    assertEquals("", viewModel.uiState.value.tagInput)
    assertTrue(viewModel.uiState.value.tags.isEmpty())
    assertTrue(tagRepository.listAll().isEmpty())
    assertFalse(viewModel.uiState.value.isTagBusy)
  }

  @Test
  fun removingATagDetachesItWithoutDeletingTheTag() = runTest {
    val note = repository.create(note(title = "Existing"))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(note.id, work.id, 1_000)

    val viewModel = newViewModel(note.id)
    advanceUntilIdle()
    assertEquals(1, viewModel.uiState.value.tags.size)

    viewModel.removeTag(work.id)
    advanceUntilIdle()

    assertTrue(viewModel.uiState.value.tags.isEmpty())
    assertTrue(noteTagRepository.tagsForNote(note.id).isEmpty())
    assertNotNull(tagRepository.get(work.id))
  }

  @Test
  fun tagWriteFailureKeepsTheInputAndSetsTheError() = runTest {
    val note = repository.create(note(title = "Existing"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()
    noteTagRepository.failAdds = true

    viewModel.onTagInputChange("Work")
    viewModel.submitTag()
    advanceUntilIdle()

    assertTrue(viewModel.uiState.value.tagError)
    assertEquals("Work", viewModel.uiState.value.tagInput)
    assertTrue(viewModel.uiState.value.tags.isEmpty())
    assertFalse(viewModel.uiState.value.isTagBusy)

    viewModel.onTagInputChange("Work again")
    assertFalse(viewModel.uiState.value.tagError)
  }

  @Test
  fun flushThenWaitsForAPendingTagWrite() = runTest {
    val note = repository.create(note(title = "Existing"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    val gate = CompletableDeferred<Unit>()
    noteTagRepository.addGate = gate
    viewModel.onTagInputChange("Work")
    viewModel.submitTag()
    runCurrent()
    assertTrue(viewModel.uiState.value.isTagBusy)

    var flushed = false
    viewModel.flushThen { flushed = true }
    runCurrent()
    assertFalse(flushed)

    gate.complete(Unit)
    advanceUntilIdle()

    assertTrue(flushed)
    assertEquals(listOf("Work"), viewModel.uiState.value.tags.map { it.name })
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
  fun aChangedSaveSchedulesIndexingOnceForThatNote() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onBodyChange(TextFieldValue("New body"))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    advanceUntilIdle()

    assertEquals(listOf(note.id), reindexScheduler.scheduledNoteIds)
  }

  @Test
  fun aBlankBodySaveAlsoSchedulesIndexing() = runTest {
    val note = repository.create(note(title = "Original", body = "Some body"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    viewModel.onBodyChange(TextFieldValue("   "))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    advanceUntilIdle()

    assertEquals(IndexState.NOT_INDEXED, repository.get(note.id)?.indexState)
    assertEquals(listOf(note.id), reindexScheduler.scheduledNoteIds)
  }

  @Test
  fun aNoOpFlushDoesNotScheduleIndexing() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()

    var flushed = false
    viewModel.flushThen { flushed = true }
    advanceUntilIdle()

    assertTrue(flushed)
    assertTrue(reindexScheduler.scheduledNoteIds.isEmpty())
  }

  @Test
  fun aFailedSaveDoesNotScheduleIndexing() = runTest {
    val note = repository.create(note(title = "Original", body = "Old"))
    val viewModel = newViewModel(note.id)
    advanceUntilIdle()
    repository.failUpdates = true

    viewModel.onBodyChange(TextFieldValue("Not saved"))
    advanceTimeBy(NoteEditorViewModel.AUTOSAVE_DEBOUNCE_MS + 1)
    runCurrent()
    advanceUntilIdle()

    assertEquals(SaveStatus.ERROR, viewModel.uiState.value.saveStatus)
    assertTrue(reindexScheduler.scheduledNoteIds.isEmpty())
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

  private fun tag(name: String): Tag = Tag(name = name, createdAt = 1_000)
}
