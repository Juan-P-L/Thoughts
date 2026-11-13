package com.thoughts.app.data

import com.thoughts.app.data.repository.GeneratedNoteRepositoryImpl
import com.thoughts.app.domain.ai.AiSourceDraft
import com.thoughts.app.domain.ai.GeneratedNoteDraft
import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiScope
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.notes.FakeReindexScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeneratedNotePersistenceTest : ObjectBoxTestBase() {

  private val scheduler = FakeReindexScheduler()

  private fun repository() =
    GeneratedNoteRepositoryImpl(
      store = store,
      dispatcher = dispatcher,
      noteRepository = noteRepository(),
      reindexScheduler = scheduler,
    )

  @Test
  fun saveCreatesOneResultRankOrderedSourcesAndAnActiveAiNote() = runTest {
    val first = noteRepository().create(note(title = "# Alpha\n[detail]", bodyMarkdown = "Alpha body"))
    val second = noteRepository().create(note(title = "Beta", bodyMarkdown = "Beta body"))
    val job =
      aiRepository().createJob(
        AiJob(
          action = AiAction.SUMMARIZE,
          scope = AiScope.SELECTION,
          sourceNoteIds = listOf(second.id, first.id),
          presetId = "summarize",
          promptTemplateVersion = "summary-v2",
          createdAt = 4_000,
          state = AiJobState.COMPLETED,
        ),
      )

    val saved =
      repository().save(
        GeneratedNoteDraft(
          jobId = job.id,
          title = "Summary of 2 notes",
          bodyMarkdown = "## 1. Beta\n\n- 29\n\n## 2. \\# Alpha \\[detail\\]\n\n- 17",
          sources =
            listOf(
              AiSourceDraft(second.id, "Beta", "  Beta\n\nbody  "),
              AiSourceDraft(first.id, first.title, "x".repeat(260)),
            ),
          createdAt = 5_000,
        ),
      )

    assertEquals("Summary of 2 notes", saved.title)
    assertEquals("## 1. Beta\n\n- 29\n\n## 2. \\# Alpha \\[detail\\]\n\n- 17", saved.bodyMarkdown)
    assertEquals(NoteOrigin.AI, saved.origin)
    assertEquals(IndexState.STALE, saved.indexState)
    assertNull(saved.deletedAt)
    assertNotNull(saved.aiResultId)

    val storedNote = noteRepository().get(saved.id)
    assertNotNull(storedNote)
    assertEquals(NoteOrigin.AI, storedNote!!.origin)
    assertEquals(saved.aiResultId, storedNote.aiResultId)

    val result = aiRepository().resultForJob(job.id)
    assertNotNull(result)
    assertEquals("## 1. Beta\n\n- 29\n\n## 2. \\# Alpha \\[detail\\]\n\n- 17", result!!.contentMarkdown)
    assertEquals(saved.id, result.savedNoteId)
    assertEquals(5_000L, result.completedAt)

    val sources = aiRepository().sourcesForResult(result.id)
    assertEquals(listOf(0, 1), sources.map { it.rank })
    assertEquals(listOf(second.id, first.id), sources.map { it.noteId })
    assertEquals(listOf("Beta", "# Alpha\n[detail]"), sources.map { it.noteTitleSnapshot })
    assertTrue(sources.all { it.chunkId == null })
    assertEquals("Beta body", sources[0].excerpt)
    assertEquals(200, sources[1].excerpt.length)

    assertEquals(listOf(saved.id), scheduler.scheduledNoteIds)
  }

  @Test
  fun savedNoteAndProvenanceSurviveAReopen() = runTest {
    val source = noteRepository().create(note(title = "Alpha", bodyMarkdown = "Alpha body"))
    val job =
      aiRepository().createJob(
        AiJob(
          action = AiAction.SUMMARIZE,
          scope = AiScope.SELECTION,
          sourceNoteIds = listOf(source.id),
          createdAt = 4_000,
          state = AiJobState.COMPLETED,
        ),
      )

    val saved =
      repository().save(
        GeneratedNoteDraft(
          jobId = job.id,
          title = "Summary of 1 note",
          bodyMarkdown = "Body",
          sources = listOf(AiSourceDraft(source.id, "Alpha", "Alpha body")),
          createdAt = 5_000,
        ),
      )

    reopenStore()

    val result = aiRepository().resultForJob(job.id)
    assertNotNull(result)
    assertEquals(saved.id, result!!.savedNoteId)
    assertEquals(listOf(source.id), aiRepository().sourcesForResult(result.id).map { it.noteId })
    val stored = noteRepository().get(saved.id)
    assertNotNull(stored)
    assertEquals("Body", stored!!.bodyMarkdown)
    assertEquals(job.id, aiRepository().getJob(job.id)?.id)
  }
}
