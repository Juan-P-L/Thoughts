package com.thoughts.app.feature.transform

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.feature.notes.FakeNoteRepository
import com.thoughts.app.feature.notes.FakeNoteTagRepository
import com.thoughts.app.feature.notes.FakeTagRepository
import com.thoughts.app.feature.notes.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class TransformSelectionViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val repository = FakeNoteRepository()
  private val tagRepository = FakeTagRepository()
  private val noteTagRepository = FakeNoteTagRepository(tagRepository)

  private fun newViewModel() =
    TransformSelectionViewModel(
      noteRepository = repository,
      tagRepository = tagRepository,
      noteTagRepository = noteTagRepository,
    )

  @Test
  fun loadsEveryActiveNoteWithItsTagsInRepositoryOrder() = runTest {
    val work = tagRepository.create(tag("Work"))
    val older = repository.create(note("Older", updatedAt = 1_000))
    val newer = repository.create(note("Newer", updatedAt = 2_000))
    noteTagRepository.add(older.id, work.id, 1_000)

    val viewModel = newViewModel()
    assertTrue(viewModel.uiState.value.isLoading)
    advanceUntilIdle()

    val state = viewModel.uiState.value
    assertFalse(state.isLoading)
    assertEquals(listOf("Newer", "Older"), state.notes.map { it.note.title })
    assertEquals(listOf(work.name), state.notes.last().tags.map { it.name })
    assertEquals(TransformPreset.SUMMARIZE, state.preset)
    assertEquals(0, state.selectedCount)
    assertFalse(state.canTransform)
    assertFalse(state.allSelected)
  }

  @Test
  fun toggleAddsAndRemovesOneNoteAndIgnoresUnknownIds() = runTest {
    val a = repository.create(note("A", updatedAt = 2_000))
    val b = repository.create(note("B", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.toggleNote(a.id)
    advanceUntilIdle()
    assertEquals(setOf(a.id), viewModel.uiState.value.selectedNoteIds)
    assertEquals(1, viewModel.uiState.value.selectedCount)
    assertTrue(viewModel.uiState.value.canTransform)

    viewModel.toggleNote(a.id)
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.selectedNoteIds.isEmpty())

    viewModel.toggleNote(999)
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.selectedNoteIds.isEmpty())
    assertEquals(setOf(a.id, b.id), viewModel.uiState.value.notes.map { it.note.id }.toSet())
  }

  @Test
  fun selectAllSelectsEveryListedNoteAndNewNotesStayUnselected() = runTest {
    val a = repository.create(note("A", updatedAt = 3_000))
    val b = repository.create(note("B", updatedAt = 2_000))
    val c = repository.create(note("C", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.selectAll()
    advanceUntilIdle()
    assertEquals(setOf(a.id, b.id, c.id), viewModel.uiState.value.selectedNoteIds)
    assertTrue(viewModel.uiState.value.allSelected)

    val late = repository.create(note("Late", updatedAt = 4_000))
    advanceUntilIdle()
    assertEquals(setOf(a.id, b.id, c.id), viewModel.uiState.value.selectedNoteIds)
    assertFalse(viewModel.uiState.value.allSelected)
    assertTrue(late.id !in viewModel.uiState.value.selectedNoteIds)
  }

  @Test
  fun deselectAllClearsTheWholeSelection() = runTest {
    val a = repository.create(note("A", updatedAt = 2_000))
    val b = repository.create(note("B", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.selectAll()
    advanceUntilIdle()
    assertEquals(2, viewModel.uiState.value.selectedCount)

    viewModel.deselectAll()
    advanceUntilIdle()
    assertTrue(viewModel.uiState.value.selectedNoteIds.isEmpty())
    assertFalse(viewModel.uiState.value.canTransform)
    assertEquals(listOf(a.id, b.id), viewModel.uiState.value.notes.map { it.note.id })
  }

  @Test
  fun aSoftDeletedSelectedNoteIsPrunedFromTheSelection() = runTest {
    val a = repository.create(note("A", updatedAt = 2_000))
    val b = repository.create(note("B", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.selectAll()
    advanceUntilIdle()
    assertEquals(2, viewModel.uiState.value.selectedCount)

    repository.softDelete(a.id, deletedAt = 5_000)
    advanceUntilIdle()

    assertEquals(setOf(b.id), viewModel.uiState.value.selectedNoteIds)
    assertEquals(1, viewModel.uiState.value.selectedCount)
    assertEquals(listOf(b.id), viewModel.uiState.value.notes.map { it.note.id })
  }

  @Test
  fun aPurgedSelectedNoteIsPrunedAndSurvivorsKeepTheirSelection() = runTest {
    val a = repository.create(note("A", updatedAt = 2_000))
    val b = repository.create(note("B", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()
    viewModel.toggleNote(a.id)
    viewModel.toggleNote(b.id)
    advanceUntilIdle()

    repository.purge(a.id)
    advanceUntilIdle()

    assertEquals(setOf(b.id), viewModel.uiState.value.selectedNoteIds)
    assertEquals(1, viewModel.uiState.value.selectedCount)

    // A later live update must not restore the pruned id.
    repository.create(note("C", updatedAt = 3_000))
    advanceUntilIdle()
    assertEquals(setOf(b.id), viewModel.uiState.value.selectedNoteIds)
  }

  @Test
  fun presetDefaultsToSummarizeAndKeepsASingleChoice() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()
    assertEquals(TransformPreset.SUMMARIZE, viewModel.uiState.value.preset)

    viewModel.selectPreset(TransformPreset.KEY_INSIGHTS)
    advanceUntilIdle()
    assertEquals(TransformPreset.KEY_INSIGHTS, viewModel.uiState.value.preset)

    viewModel.selectPreset(TransformPreset.TIMELINE)
    viewModel.selectPreset(TransformPreset.TIMELINE)
    advanceUntilIdle()
    assertEquals(TransformPreset.TIMELINE, viewModel.uiState.value.preset)
  }

  @Test
  fun handoffUsesRenderedOrderAndTheSelectedPreset() = runTest {
    val a = repository.create(note("A", updatedAt = 3_000))
    repository.create(note("B", updatedAt = 2_000))
    val c = repository.create(note("C", updatedAt = 1_000))
    val viewModel = newViewModel()
    advanceUntilIdle()

    // Toggle in reverse order: the handoff must still follow the rendered updated-at order.
    viewModel.toggleNote(c.id)
    viewModel.toggleNote(a.id)
    viewModel.selectPreset(TransformPreset.KEY_INSIGHTS)
    advanceUntilIdle()

    assertEquals(
      TransformHandoff(sourceNoteIds = listOf(a.id, c.id), presetId = "key_insights"),
      viewModel.handoff(),
    )
  }

  @Test
  fun handoffIsNullWhenNothingIsSelected() = runTest {
    repository.create(note("A"))
    val viewModel = newViewModel()
    advanceUntilIdle()

    assertNull(viewModel.handoff())

    viewModel.toggleNote(viewModel.uiState.value.notes.single().note.id)
    advanceUntilIdle()
    assertEquals("summarize", viewModel.handoff()?.presetId)

    viewModel.deselectAll()
    advanceUntilIdle()
    assertNull(viewModel.handoff())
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
