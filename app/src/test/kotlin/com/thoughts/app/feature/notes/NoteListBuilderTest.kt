package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteListBuilderTest {

  private val work = tag(id = 1, name = "Work")
  private val urgent = tag(id = 2, name = "Urgent")
  private val personal = tag(id = 3, name = "Personal")
  private val unused = tag(id = 4, name = "Unused")

  private val noteA = note(id = 10, title = "A", updatedAt = 3_000)
  private val noteB = note(id = 11, title = "B", updatedAt = 2_000)
  private val noteC = note(id = 12, title = "C", updatedAt = 1_000)

  private val notes = listOf(noteA, noteB, noteC)
  private val tags = listOf(work, urgent, personal, unused)
  private val links =
    listOf(
      NoteTag(noteId = noteA.id, tagId = work.id, createdAt = 1_000),
      NoteTag(noteId = noteB.id, tagId = work.id, createdAt = 1_000),
      NoteTag(noteId = noteB.id, tagId = urgent.id, createdAt = 1_000),
      NoteTag(noteId = noteC.id, tagId = personal.id, createdAt = 1_000),
    )

  @Test
  fun emptySelectionShowsEveryNoteInRepositoryOrder() {
    val content = buildNoteList(notes, tags, links, selectedTagIds = emptySet())

    assertEquals(listOf(noteA.id, noteB.id, noteC.id), content.visibleItems.map { it.note.id })
    assertEquals(listOf(noteA.id, noteB.id, noteC.id), content.items.map { it.note.id })
    assertTrue(content.effectiveSelectedTagIds.isEmpty())
  }

  @Test
  fun filteringByOneTagReturnsTheMatchingNotes() {
    val content = buildNoteList(notes, tags, links, selectedTagIds = setOf(work.id))

    assertEquals(listOf(noteA.id, noteB.id), content.visibleItems.map { it.note.id })
    assertEquals(setOf(work.id), content.effectiveSelectedTagIds)
  }

  @Test
  fun filteringByTwoTagsUsesIntersection() {
    val content = buildNoteList(notes, tags, links, selectedTagIds = setOf(work.id, urgent.id))

    assertEquals(listOf(noteB.id), content.visibleItems.map { it.note.id })
  }

  @Test
  fun aDisjointTwoTagSelectionMatchesNothing() {
    val content = buildNoteList(notes, tags, links, selectedTagIds = setOf(work.id, personal.id))

    assertTrue(content.visibleItems.isEmpty())
  }

  @Test
  fun filterTagsOnlyContainTagsUsedByAnActiveNote() {
    val content = buildNoteList(notes, tags, links, selectedTagIds = emptySet())

    assertEquals(listOf(personal.id, urgent.id, work.id), content.filterTags.map { it.id })
    assertTrue(content.filterTags.none { it.id == unused.id })
  }

  @Test
  fun staleSelectionIsPrunedToTagsInUse() {
    val content =
      buildNoteList(notes, tags, links, selectedTagIds = setOf(work.id, unused.id))

    assertEquals(setOf(work.id), content.effectiveSelectedTagIds)
    assertEquals(listOf(noteA.id, noteB.id), content.visibleItems.map { it.note.id })
  }

  @Test
  fun orphanLinksAndMissingTagsAreIgnored() {
    val orphanLinks =
      listOf(
        NoteTag(noteId = 999, tagId = work.id, createdAt = 1_000),
        NoteTag(noteId = noteA.id, tagId = 999, createdAt = 1_000),
      )

    val content = buildNoteList(notes, tags, orphanLinks, selectedTagIds = emptySet())

    assertTrue(content.filterTags.isEmpty())
    assertTrue(content.items.all { item -> item.tags.isEmpty() })
    assertEquals(3, content.visibleItems.size)
  }

  @Test
  fun itemTagsAreSortedByNormalizedName() {
    val upper = tag(id = 20, name = "Zebra")
    val lower = tag(id = 21, name = "alpha")
    val links =
      listOf(
        NoteTag(noteId = noteA.id, tagId = upper.id, createdAt = 1_000),
        NoteTag(noteId = noteA.id, tagId = lower.id, createdAt = 1_000),
      )

    val content =
      buildNoteList(listOf(noteA), listOf(upper, lower), links, selectedTagIds = emptySet())

    assertEquals(listOf("alpha", "Zebra"), content.items.single().tags.map { it.name })
  }

  @Test
  fun notesWithoutTagsKeepEmptyTagLists() {
    val content =
      buildNoteList(
        notes = listOf(noteA),
        tags = tags,
        links = emptyList(),
        selectedTagIds = emptySet(),
      )

    assertTrue(content.items.single().tags.isEmpty())
    assertTrue(content.filterTags.isEmpty())
  }

  @Test
  fun duplicateLinksDoNotDuplicateChips() {
    val duplicated =
      listOf(
        NoteTag(noteId = noteA.id, tagId = work.id, createdAt = 1_000),
        NoteTag(noteId = noteA.id, tagId = work.id, createdAt = 2_000),
      )

    val content =
      buildNoteList(listOf(noteA), tags, duplicated, selectedTagIds = emptySet())

    assertEquals(listOf(work.id), content.items.single().tags.map { it.id })
  }

  private fun note(id: Long, title: String, updatedAt: Long): Note =
    Note(
      id = id,
      title = title,
      bodyMarkdown = "body",
      origin = NoteOrigin.USER,
      createdAt = 1_000,
      updatedAt = updatedAt,
      indexState = IndexState.NOT_INDEXED,
    )

  private fun tag(id: Long, name: String): Tag = Tag(id = id, name = name, createdAt = 1_000)
}
