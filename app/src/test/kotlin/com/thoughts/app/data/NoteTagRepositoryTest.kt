package com.thoughts.app.data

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
}
