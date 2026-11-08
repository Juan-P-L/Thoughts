package com.thoughts.app.data

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTagRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun aNoteTagRelationSurvivesAReopen() = runTest {
    val note = noteRepository().create(note(title = "Linked note"))
    val tag = tagRepository().create(tag("Work"))
    noteTagRepository().add(note.id, tag.id, createdAt = 1_000)

    reopenStore()

    assertEquals(listOf(tag.id), noteTagRepository().tagsForNote(note.id).map { it.id })
    assertEquals(listOf(note.id), noteTagRepository().noteIdsForTag(tag.id))
  }

  @Test
  fun addingTheSamePairTwiceIsIdempotent() = runTest {
    val note = noteRepository().create(note())
    val tag = tagRepository().create(tag())

    val first = noteTagRepository().add(note.id, tag.id, createdAt = 1_000)
    val second = noteTagRepository().add(note.id, tag.id, createdAt = 2_000)

    assertEquals(first.id, second.id)
    assertEquals(1, noteTagRepository().tagsForNote(note.id).size)
  }

  @Test
  fun removingLinksKeepsTheNoteAndTheTag() = runTest {
    val note = noteRepository().create(note())
    val work = tagRepository().create(tag("Work"))
    val personal = tagRepository().create(tag("Personal"))
    noteTagRepository().add(note.id, work.id, createdAt = 1_000)
    noteTagRepository().add(note.id, personal.id, createdAt = 1_000)

    assertTrue(noteTagRepository().remove(note.id, work.id))
    assertEquals(listOf("Personal"), noteTagRepository().tagsForNote(note.id).map { it.name })

    noteTagRepository().deleteForNote(note.id)
    assertTrue(noteTagRepository().tagsForNote(note.id).isEmpty())
    assertNotNull(noteRepository().get(note.id))
    assertNotNull(tagRepository().get(work.id))
    assertEquals(personal.id, tagRepository().findByName("personal")?.id)
  }

  @Test
  fun observeAllEmitsLinksOrderedByNoteThenTag() = runTest {
    val repository = noteTagRepository()
    assertTrue(repository.observeAll().first().isEmpty())

    val firstNote = noteRepository().create(note(title = "First"))
    val secondNote = noteRepository().create(note(title = "Second"))
    val work = tagRepository().create(tag("Work"))
    val personal = tagRepository().create(tag("Personal"))

    noteTagRepository().add(noteId = firstNote.id, tagId = personal.id, createdAt = 1_000)
    noteTagRepository().add(noteId = secondNote.id, tagId = work.id, createdAt = 1_000)
    noteTagRepository().add(noteId = firstNote.id, tagId = work.id, createdAt = 1_000)

    assertEquals(
      listOf(firstNote.id to work.id, firstNote.id to personal.id, secondNote.id to work.id),
      repository.observeAll().first().map { it.noteId to it.tagId },
    )
  }

  @Test
  fun observeAllReflectsIdempotentAddsRemovesAndDeleteForNote() = runTest {
    val repository = noteTagRepository()
    val firstNote = noteRepository().create(note(title = "First"))
    val secondNote = noteRepository().create(note(title = "Second"))
    val work = tagRepository().create(tag("Work"))
    val personal = tagRepository().create(tag("Personal"))

    repository.add(firstNote.id, work.id, createdAt = 1_000)
    repository.add(firstNote.id, work.id, createdAt = 2_000)
    assertEquals(1, repository.observeAll().first().size)

    repository.add(secondNote.id, personal.id, createdAt = 1_000)
    assertEquals(2, repository.observeAll().first().size)

    assertTrue(repository.remove(firstNote.id, work.id))
    assertEquals(listOf(secondNote.id to personal.id), repository.observeAll().first().map { it.noteId to it.tagId })

    repository.deleteForNote(secondNote.id)
    assertTrue(repository.observeAll().first().isEmpty())
  }
}
