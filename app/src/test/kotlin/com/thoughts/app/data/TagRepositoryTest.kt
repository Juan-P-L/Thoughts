package com.thoughts.app.data

import com.thoughts.app.domain.repository.TagNameConflictException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TagRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun createReadAndRenameATag() = runTest {
    val repository = tagRepository()
    val created = repository.create(tag("Work"))

    assertTrue(created.id > 0)
    assertEquals("Work", repository.get(created.id)?.name)

    val renamed = repository.update(created.copy(name = "Office"))
    assertEquals("Office", renamed.name)
    assertEquals(created.id, repository.findByName("office")?.id)
  }

  @Test
  fun getOrCreateIsCaseInsensitive() = runTest {
    val repository = tagRepository()
    val work = repository.create(tag("Work"))

    val same = repository.getOrCreate("work", createdAt = 9_000)

    assertEquals(work.id, same.id)
    assertEquals("Work", same.name)
    assertEquals(1, repository.listAll().size)
  }

  @Test
  fun renameToAnExistingNameThrowsTagNameConflict() = runTest {
    val repository = tagRepository()
    repository.create(tag("Work"))
    val personal = repository.create(tag("Personal"))

    val failure = runCatching { repository.update(personal.copy(name = "WORK")) }.exceptionOrNull()

    assertTrue(failure is TagNameConflictException)
  }

  @Test
  fun deletingATagRemovesItsLinksButKeepsTheNotes() = runTest {
    val note = noteRepository().create(note(title = "Keep me"))
    val tag = tagRepository().create(tag("Work"))
    noteTagRepository().add(note.id, tag.id, createdAt = 1_000)

    assertTrue(tagRepository().delete(tag.id))

    assertNotNull(noteRepository().get(note.id))
    assertTrue(noteTagRepository().tagsForNote(note.id).isEmpty())
    assertTrue(noteTagRepository().noteIdsForTag(tag.id).isEmpty())
  }

  @Test
  fun observeAllEmitsTheInitialListInNormalizedNameOrder() = runTest {
    val repository = tagRepository()

    assertTrue(repository.observeAll().first().isEmpty())

    repository.create(tag("zeta"))
    repository.create(tag("Alpha"))
    repository.create(tag("Beta"))

    assertEquals(
      listOf("Alpha", "Beta", "zeta"),
      repository.observeAll().first().map { it.name },
    )
  }

  @Test
  fun observeAllReflectsUpdateAndDelete() = runTest {
    val repository = tagRepository()
    val alpha = repository.create(tag("Alpha"))
    repository.create(tag("Zeta"))

    repository.update(alpha.copy(name = "Beta"))
    assertEquals(listOf("Beta", "Zeta"), repository.observeAll().first().map { it.name })

    assertTrue(repository.delete(alpha.id))
    assertEquals(listOf("Zeta"), repository.observeAll().first().map { it.name })
  }

  @Test
  fun getOrCreateOfAnExistingTagDoesNotCreateASecondRow() = runTest {
    val repository = tagRepository()
    repository.create(tag("Work"))

    repository.getOrCreate("WORK", createdAt = 9_000)

    assertEquals(1, repository.observeAll().first().size)
  }
}
