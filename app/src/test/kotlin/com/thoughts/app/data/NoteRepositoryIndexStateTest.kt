package com.thoughts.app.data

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class NoteRepositoryIndexStateTest : ObjectBoxTestBase() {

  @Test
  fun theStateChangesWithoutTouchingContentOrUpdatedAtAndSurvivesAReopen() = runTest {
    val repository = noteRepository()
    val created =
      repository.create(
        note(
          title = "Keep me",
          bodyMarkdown = "Body v1",
          updatedAt = 1_000,
          indexState = IndexState.STALE,
        ),
      )

    val updated =
      repository.setIndexStateIfBodyUnchanged(created.id, "Body v1", IndexState.CHUNKED)

    assertNotNull(updated)
    assertEquals(IndexState.CHUNKED, updated!!.indexState)
    assertEquals("Body v1", updated.bodyMarkdown)
    assertEquals("Keep me", updated.title)
    assertEquals(1_000L, updated.updatedAt)

    reopenStore()

    val reopened = noteRepository()
    val stored = updatedNote(reopened, created.id)
    assertEquals(IndexState.CHUNKED, stored.indexState)
    assertEquals("Body v1", stored.bodyMarkdown)
    assertEquals(1_000L, stored.updatedAt)
  }

  @Test
  fun aChangedBodyRejectsTheStaleWriter() = runTest {
    val repository = noteRepository()
    val created = repository.create(note(bodyMarkdown = "Current body", indexState = IndexState.STALE))

    val updated =
      repository.setIndexStateIfBodyUnchanged(created.id, "Old body", IndexState.CHUNKED)

    assertNull(updated)
    assertEquals(IndexState.STALE, updatedNote(repository, created.id).indexState)
  }

  @Test
  fun missingAndSoftDeletedNotesAreNotWritable() = runTest {
    val repository = noteRepository()

    assertNull(repository.setIndexStateIfBodyUnchanged(404, "anything", IndexState.CHUNKED))

    val created = repository.create(note(bodyMarkdown = "Body", indexState = IndexState.STALE))
    repository.softDelete(created.id, deletedAt = 2_000)

    assertNull(repository.setIndexStateIfBodyUnchanged(created.id, "Body", IndexState.CHUNKED))
    assertEquals(IndexState.STALE, updatedNote(repository, created.id).indexState)
  }

  @Test
  fun anEditDuringIndexingWinsOverTheChunkedWrite() = runTest {
    val repository = noteRepository()
    val created = repository.create(note(bodyMarkdown = "Body v1", indexState = IndexState.STALE))

    assertNotNull(
      repository.setIndexStateIfBodyUnchanged(created.id, "Body v1", IndexState.INDEXING),
    )
    repository.update(
      updatedNote(repository, created.id).copy(
        bodyMarkdown = "Body v2",
        updatedAt = 3_000,
        indexState = IndexState.STALE,
      ),
    )

    val chunked = repository.setIndexStateIfBodyUnchanged(created.id, "Body v1", IndexState.CHUNKED)

    assertNull(chunked)
    assertEquals(IndexState.STALE, updatedNote(repository, created.id).indexState)
    assertEquals("Body v2", updatedNote(repository, created.id).bodyMarkdown)
  }

  private suspend fun updatedNote(repository: NoteRepository, id: Long) =
    requireNotNull(repository.get(id))
}
