package com.thoughts.app.data

import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AiRepositoryInterruptedJobsTest : ObjectBoxTestBase() {

  private suspend fun job(state: AiJobState, createdAt: Long): AiJob =
    aiRepository().createJob(
      AiJob(
        action = AiAction.SUMMARIZE,
        scope = AiScope.SELECTION,
        createdAt = createdAt,
        state = state,
      ),
    )

  @Test
  fun onlyOlderNonTerminalJobsBecomeFailed() = runTest {
    val queued = job(AiJobState.QUEUED, 1_000)
    val retrieving = job(AiJobState.RETRIEVING, 1_000)
    val generating = job(AiJobState.GENERATING, 1_500)
    val streaming = job(AiJobState.STREAMING, 2_000)
    val completed = job(AiJobState.COMPLETED, 1_000)
    val cancelled = job(AiJobState.CANCELLED, 1_000)
    val failed = job(AiJobState.FAILED, 1_000)
    val future = job(AiJobState.GENERATING, 3_000)

    val changed = aiRepository().failIncompleteJobs(atMillis = 2_000, error = "interrupted")

    assertEquals(4, changed)
    listOf(queued, retrieving, generating, streaming).forEach { original ->
      val reloaded = aiRepository().getJob(original.id)
      assertEquals(AiJobState.FAILED, reloaded?.state)
      assertEquals("interrupted", reloaded?.error)
    }
    assertEquals(AiJobState.COMPLETED, aiRepository().getJob(completed.id)?.state)
    assertEquals(AiJobState.CANCELLED, aiRepository().getJob(cancelled.id)?.state)
    assertEquals(AiJobState.FAILED, aiRepository().getJob(failed.id)?.state)
    assertNull(aiRepository().getJob(failed.id)?.error)
    assertEquals(AiJobState.GENERATING, aiRepository().getJob(future.id)?.state)
    assertNull(aiRepository().getJob(future.id)?.error)
  }
}
