package com.thoughts.app.data

import com.thoughts.app.domain.model.IndexState
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun createReadAndUpdateSurviveAReopen() = runTest {
    val repository = noteRepository()
    val created = repository.create(note(title = "First note", bodyMarkdown = "# Hello"))

    assertTrue(created.id > 0)
    assertEquals("First note", repository.get(created.id)?.title)

    repository.update(
      created.copy(
        title = "Renamed note",
        bodyMarkdown = "Body v2",
        updatedAt = 2_000,
        indexState = IndexState.STALE,
      ),
    )

    reopenStore()

    val reopened = noteRepository().get(created.id)
    assertNotNull(reopened)
    assertEquals("Renamed note", reopened!!.title)
    assertEquals("Body v2", reopened.bodyMarkdown)
    assertEquals(IndexState.STALE, reopened.indexState)
    assertEquals(2_000, reopened.updatedAt)
  }

  @Test
  fun softDeleteHidesTheNoteAndRestoreBringsItBack() = runTest {
    val repository = noteRepository()
    val created = repository.create(note(title = "Undo me"))

    assertTrue(repository.softDelete(created.id, deletedAt = 5_000))
    assertTrue(repository.listActive().isEmpty())
    assertNotNull("The soft-deleted row must still exist", repository.get(created.id))

    assertTrue(repository.restore(created.id))
    assertEquals(listOf(created.id), repository.listActive().map { it.id })
  }

  @Test
  fun purgeRemovesTheNoteTagsChunksAndEmbeddings() = runTest {
    val note = noteRepository().create(note(title = "Purge me"))
    val tag = tagRepository().create(tag("Work"))
    noteTagRepository().add(note.id, tag.id, createdAt = 1_000)
    val chunk = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id))).single()
    val embedding = embeddingRepository().put(embedding(chunk.id))

    assertTrue(noteRepository().purge(note.id))

    assertNull(noteRepository().get(note.id))
    assertTrue(noteTagRepository().tagsForNote(note.id).isEmpty())
    assertTrue(chunkRepository().getForNote(note.id).isEmpty())
    assertNull(embeddingRepository().getByChunkAndModel(chunk.id, embedding.modelId))
    assertNotNull("Tags are not owned by a note", tagRepository().get(tag.id))
    assertFalse(noteRepository().purge(note.id))
  }
}
