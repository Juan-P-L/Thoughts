package com.thoughts.app.ai.indexing

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InProcessReindexSchedulerTest {

  @Test
  fun duplicateRequestsForTheSameNoteAreCoalesced() = runTest {
    val processed = mutableListOf<Long>()
    val scheduler = InProcessReindexScheduler(this) { processed.add(it) }

    scheduler.schedule(1)
    scheduler.schedule(1)
    scheduler.schedule(1)
    advanceUntilIdle()

    assertEquals(listOf(1L), processed)
  }

  @Test
  fun passesNeverInterleave() = runTest {
    val processed = mutableListOf<Long>()
    var active = 0
    var maxActive = 0
    val gate = CompletableDeferred<Unit>()
    val scheduler =
      InProcessReindexScheduler(this) { noteId ->
        active++
        maxActive = maxOf(maxActive, active)
        if (noteId == 1L) gate.await()
        active--
        processed.add(noteId)
      }

    scheduler.schedule(1)
    scheduler.schedule(2)
    runCurrent()

    assertEquals(1, maxActive)
    assertTrue(processed.isEmpty())

    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(1, maxActive)
    assertEquals(listOf(1L, 2L), processed)
  }

  @Test
  fun aNoteScheduledDuringAnotherPassIsQueuedAfterIt() = runTest {
    val processed = mutableListOf<Long>()
    val gate = CompletableDeferred<Unit>()
    val scheduler =
      InProcessReindexScheduler(this) { noteId ->
        if (noteId == 1L) gate.await()
        processed.add(noteId)
      }

    scheduler.schedule(1)
    runCurrent()
    scheduler.schedule(2)
    scheduler.schedule(3)
    gate.complete(Unit)
    advanceUntilIdle()

    assertEquals(listOf(1L, 2L, 3L), processed)
  }

  @Test
  fun theSameNoteRunsAgainAfterItsPassCompleted() = runTest {
    val processed = mutableListOf<Long>()
    val scheduler = InProcessReindexScheduler(this) { processed.add(it) }

    scheduler.schedule(1)
    advanceUntilIdle()
    scheduler.schedule(1)
    advanceUntilIdle()

    assertEquals(listOf(1L, 1L), processed)
  }

  @Test
  fun aFailingPassDoesNotStopTheQueue() = runTest {
    val processed = mutableListOf<Long>()
    val scheduler =
      InProcessReindexScheduler(this) { noteId ->
        if (noteId == 1L) throw IllegalStateException("boom")
        processed.add(noteId)
      }

    scheduler.schedule(1)
    scheduler.schedule(2)
    advanceUntilIdle()

    assertEquals(listOf(2L), processed)
  }
}
