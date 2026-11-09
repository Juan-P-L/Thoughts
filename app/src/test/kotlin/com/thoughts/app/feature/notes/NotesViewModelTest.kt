package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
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
  private val tagRepository = FakeTagRepository()
  private val noteTagRepository = FakeNoteTagRepository(tagRepository)
  private var now = 10_000L

  private fun newViewModel() =
    NotesViewModel(
      repository = repository,
      tagRepository = tagRepository,
      noteTagRepository = noteTagRepository,
      nowMillis = { now },
    )

  @Test
  fun loadsTheObservedNotesAndStopsLoading() = runTest {
    repository.create(note(title = "Older", updatedAt = 1_000))
    repository.create(note(title = "Newer", updatedAt = 2_000))

    val viewModel = newViewModel()
    advanceUntilIdle()

    assertFalse(viewModel.uiState.value.isLoading)
    assertEquals(listOf("Newer", "Older"), viewModel.uiState.value.notes.map { it.note.title })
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
    assertEquals(listOf(created.id), viewModel.uiState.value.notes.map { it.note.id })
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

    assertEquals(listOf(note.id), viewModel.uiState.value.notes.map { it.note.id })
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

  @Test
  fun filteringByOneTagShowsOnlyThatTag() = runTest {
    val a = repository.create(note(title = "A", updatedAt = 3_000))
    val b = repository.create(note(title = "B", updatedAt = 2_000))
    val c = repository.create(note(title = "C", updatedAt = 1_000))
    val work = tagRepository.create(tag("Work"))
    val personal = tagRepository.create(tag("Personal"))
    noteTagRepository.add(a.id, work.id, 1_000)
    noteTagRepository.add(b.id, work.id, 1_000)
    noteTagRepository.add(c.id, personal.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()

    assertEquals(listOf("A", "B", "C"), viewModel.uiState.value.visibleNotes.map { it.note.title })

    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()

    assertEquals(setOf(work.id), viewModel.uiState.value.selectedTagIds)
    assertEquals(listOf("A", "B"), viewModel.uiState.value.visibleNotes.map { it.note.title })
  }

  @Test
  fun filteringByTwoTagsUsesIntersection() = runTest {
    val a = repository.create(note(title = "A", updatedAt = 3_000))
    val b = repository.create(note(title = "B", updatedAt = 2_000))
    val c = repository.create(note(title = "C", updatedAt = 1_000))
    val work = tagRepository.create(tag("Work"))
    val urgent = tagRepository.create(tag("Urgent"))
    val personal = tagRepository.create(tag("Personal"))
    noteTagRepository.add(a.id, work.id, 1_000)
    noteTagRepository.add(b.id, work.id, 1_000)
    noteTagRepository.add(b.id, urgent.id, 1_000)
    noteTagRepository.add(c.id, personal.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(listOf("A", "B"), viewModel.uiState.value.visibleNotes.map { it.note.title })

    viewModel.toggleTagFilter(urgent.id)
    advanceUntilIdle()
    assertEquals(setOf(work.id, urgent.id), viewModel.uiState.value.selectedTagIds)
    assertEquals(listOf("B"), viewModel.uiState.value.visibleNotes.map { it.note.title })

    viewModel.toggleTagFilter(work.id)
    viewModel.toggleTagFilter(personal.id)
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.visibleNotes.isEmpty())
  }

  @Test
  fun clearingTheFiltersShowsEveryActiveNote() = runTest {
    val a = repository.create(note(title = "A", updatedAt = 2_000))
    val b = repository.create(note(title = "B", updatedAt = 1_000))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(a.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(listOf("A"), viewModel.uiState.value.visibleNotes.map { it.note.title })

    viewModel.clearTagFilters()
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.selectedTagIds.isEmpty())
    assertEquals(listOf("A", "B"), viewModel.uiState.value.visibleNotes.map { it.note.title })
    assertEquals(listOf("A", "B"), viewModel.uiState.value.notes.map { it.note.title })
    assertEquals(b.id, viewModel.uiState.value.notes.last().note.id)
  }

  @Test
  fun staleSelectionIsPrunedAndDoesNotReappear() = runTest {
    val note = repository.create(note(title = "Only note"))
    val other = repository.create(note(title = "Other", updatedAt = 2_000))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(note.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(setOf(work.id), viewModel.uiState.value.selectedTagIds)

    noteTagRepository.remove(note.id, work.id)
    advanceUntilIdle()

    assertTrue(viewModel.uiState.value.selectedTagIds.isEmpty())
    assertTrue(viewModel.uiState.value.filterTags.isEmpty())
    assertEquals(2, viewModel.uiState.value.visibleNotes.size)
    assertTrue(viewModel.uiState.value.visibleNotes.any { it.note.id == other.id })

    // Reusing the tag must not silently restore an old selection.
    noteTagRepository.add(note.id, work.id, 1_000)
    advanceUntilIdle()
    assertEquals(listOf(work.id), viewModel.uiState.value.filterTags.map { it.id })
    assertTrue(viewModel.uiState.value.selectedTagIds.isEmpty())
    assertEquals(2, viewModel.uiState.value.visibleNotes.size)
  }

  @Test
  fun filterRowOnlyOffersTagsUsedByActiveNotes() = runTest {
    val note = repository.create(note(title = "Tagged"))
    val work = tagRepository.create(tag("Work"))
    tagRepository.create(tag("Unused"))
    noteTagRepository.add(note.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()

    assertEquals(listOf(work.id), viewModel.uiState.value.filterTags.map { it.id })
  }

  @Test
  fun togglingAnUnknownTagIsIgnored() = runTest {
    repository.create(note(title = "Note"))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.toggleTagFilter(999)

    assertTrue(viewModel.uiState.value.selectedTagIds.isEmpty())
  }

  @Test
  fun createNoteClearsActiveFilters() = runTest {
    val tagged = repository.create(note(title = "Tagged", updatedAt = 1_000))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(tagged.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(1, viewModel.uiState.value.visibleNotes.size)

    var opened: Long? = null
    viewModel.createNote { opened = it }
    advanceUntilIdle()

    assertNotNull(opened)
    assertTrue(viewModel.uiState.value.selectedTagIds.isEmpty())
    assertEquals(2, viewModel.uiState.value.visibleNotes.size)
  }

  @Test
  fun searchFiltersLiveNotesAndClearingQueryPreservesTagFilters() = runTest {
    val title = repository.create(note(title = "Coast trip", updatedAt = 3_000))
    val body = repository.create(note(title = "Weekend", updatedAt = 2_000).copy(bodyMarkdown = "Trip to the coast"))
    val groceries = repository.create(note(title = "Groceries", updatedAt = 1_000))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(body.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.setSearchQuery("coast trip")
    advanceUntilIdle()
    assertEquals(listOf(title.id, body.id), viewModel.uiState.value.visibleNotes.map { it.note.id })

    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(listOf(body.id), viewModel.uiState.value.visibleNotes.map { it.note.id })

    viewModel.setSearchQuery("")
    advanceUntilIdle()
    assertEquals(setOf(work.id), viewModel.uiState.value.selectedTagIds)
    assertEquals(listOf(body.id), viewModel.uiState.value.visibleNotes.map { it.note.id })
    assertTrue(groceries.id !in viewModel.uiState.value.visibleNotes.map { it.note.id })
  }

  @Test
  fun searchResultsUpdateLiveWhenANoteIsCreatedWhileQueryAndTagSelectionStaySelected() = runTest {
    val existing = repository.create(note(title = "Coast trip", updatedAt = 2_000))
    val work = tagRepository.create(tag("Work"))
    noteTagRepository.add(existing.id, work.id, 1_000)

    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.setSearchQuery("coast trip")
    viewModel.toggleTagFilter(work.id)
    advanceUntilIdle()
    assertEquals(listOf(existing.id), viewModel.uiState.value.visibleNotes.map { it.note.id })

    // A repository observation adds a matching note, but the tag filter still hides it.
    val created = repository.create(note(title = "Coast trip plans", updatedAt = 3_000))
    advanceUntilIdle()
    assertEquals(listOf(existing.id), viewModel.uiState.value.visibleNotes.map { it.note.id })
    assertEquals("coast trip", viewModel.uiState.value.searchQuery)
    assertEquals(setOf(work.id), viewModel.uiState.value.selectedTagIds)

    noteTagRepository.add(created.id, work.id, 1_000)
    advanceUntilIdle()

    assertEquals(
      listOf(created.id, existing.id),
      viewModel.uiState.value.visibleNotes.map { it.note.id },
    )
    assertEquals("coast trip", viewModel.uiState.value.searchQuery)
    assertEquals(setOf(work.id), viewModel.uiState.value.selectedTagIds)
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

  private fun tag(name: String): Tag = Tag(name = name, createdAt = 1_000)
}
