package com.thoughts.app.data

import com.thoughts.app.domain.model.IndexState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteRepositoryObservationTest : ObjectBoxTestBase() {

  @Test
  fun observeActiveEmitsTheInitialAndUpdatedLists() = runTest {
    val repository = noteRepository()

    assertEquals(emptyList<Long>(), repository.observeActive().first().map { it.id })

    val first = repository.create(note(title = "First", updatedAt = 1_000))
    assertEquals(listOf(first.id), repository.observeActive().first().map { it.id })

    val second = repository.create(note(title = "Second", updatedAt = 2_000))
    assertEquals(listOf(second.id, first.id), repository.observeActive().first().map { it.id })
  }

  @Test
  fun observeActiveExcludesSoftDeletedNotesAndRestoreBringsThemBack() = runTest {
    val repository = noteRepository()
    val note = repository.create(note(title = "Undo"))

    assertTrue(repository.softDelete(note.id, deletedAt = 5_000))
    assertTrue(repository.observeActive().first().isEmpty())

    assertTrue(repository.restore(note.id))
    assertEquals(listOf(note.id), repository.observeActive().first().map { it.id })
  }

  @Test
  fun observeActiveReflectsUpdatesAndUpdatesTheOrder() = runTest {
    val repository = noteRepository()
    val first = repository.create(note(title = "First", updatedAt = 1_000))
    val second = repository.create(note(title = "Second", updatedAt = 2_000))

    repository.update(first.copy(title = "First edited", updatedAt = 3_000, indexState = IndexState.STALE))

    val active = repository.observeActive().first()
    assertEquals(listOf(first.id, second.id), active.map { it.id })
    assertEquals("First edited", active.first().title)
    assertEquals(IndexState.STALE, active.first().indexState)
  }

  @Test
  fun purgeDeletedBeforePurgesOnlyExpiredRows() = runTest {
    val repository = noteRepository()
    val expired = repository.create(note(title = "Expired", updatedAt = 1_000))
    val pending = repository.create(note(title = "Pending", updatedAt = 2_000))
    repository.softDelete(expired.id, deletedAt = 1_000)
    repository.softDelete(pending.id, deletedAt = 5_000)

    assertEquals(1, repository.purgeDeletedBefore(2_000))
    assertNull(repository.get(expired.id))
    assertNotNull(repository.get(pending.id))
  }

  @Test
  fun purgeDeletedBeforeMaxValueFinalizesEverySoftDelete() = runTest {
    val repository = noteRepository()
    val first = repository.create(note(title = "First"))
    val second = repository.create(note(title = "Second"))
    repository.softDelete(first.id, deletedAt = 1_000)
    repository.softDelete(second.id, deletedAt = 2_000)

    assertEquals(2, repository.purgeDeletedBefore(Long.MAX_VALUE))
    assertNull(repository.get(first.id))
    assertNull(repository.get(second.id))
    assertEquals(0, repository.purgeDeletedBefore(Long.MAX_VALUE))
  }
}
