package com.thoughts.app.data

import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiResult
import com.thoughts.app.domain.model.AiScope
import com.thoughts.app.domain.model.AiSource
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AiRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun provenanceSurvivesSourceNotePurgeAndReopen() = runTest {
    val note = noteRepository().create(note(title = "Source note"))
    val chunk = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id))).single()

    val job = aiRepository().createJob(
      AiJob(
        action = AiAction.SUMMARIZE,
        scope = AiScope.SELECTION,
        sourceNoteIds = listOf(note.id),
        presetId = "key-insights",
        userPrompt = "Focus on risks",
        llmModelVersion = "gemma3-1b-it-int4",
        embeddingModelVersion = "embeddinggemma-300m",
        promptTemplateVersion = "v1",
        createdAt = 1_000,
        state = AiJobState.GENERATING,
      ),
    )
    val result = aiRepository().createResult(
      AiResult(jobId = job.id, contentMarkdown = "# Result", createdAt = 2_000),
    )
    val source = aiRepository().addSource(
      AiSource(
        resultId = result.id,
        noteId = note.id,
        chunkId = chunk.id,
        rank = 1,
        excerpt = "the supporting excerpt",
        noteTitleSnapshot = "Source note",
      ),
    )

    noteRepository().purge(note.id)
    reopenStore()

    assertNotNull(aiRepository().getJob(job.id))
    val reloadedResult = aiRepository().resultForJob(job.id)
    assertNotNull(reloadedResult)
    assertEquals("# Result", reloadedResult!!.contentMarkdown)

    val sources = aiRepository().sourcesForResult(result.id)
    assertEquals(1, sources.size)
    assertEquals(source.id, sources.single().id)
    assertEquals(note.id, sources.single().noteId)
    assertEquals(1, sources.single().rank)
    assertEquals("the supporting excerpt", sources.single().excerpt)
    assertEquals("Source note", sources.single().noteTitleSnapshot)
    assertEquals(chunk.id, sources.single().chunkId)
  }

  @Test
  fun updateJobPersistsStateAndError() = runTest {
    val job = aiRepository().createJob(
      AiJob(
        action = AiAction.ASK,
        scope = AiScope.LIBRARY,
        createdAt = 1_000,
        state = AiJobState.QUEUED,
      ),
    )

    aiRepository().updateJob(job.copy(state = AiJobState.FAILED, error = "cancelled"))

    val reloaded = aiRepository().getJob(job.id)
    assertEquals(AiJobState.FAILED, reloaded?.state)
    assertEquals("cancelled", reloaded?.error)
    assertEquals(emptyList<Long>(), reloaded?.sourceNoteIds)
    assertNull(aiRepository().getResult(999))
  }
}
