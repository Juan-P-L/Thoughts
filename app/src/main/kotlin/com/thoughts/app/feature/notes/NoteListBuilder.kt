package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.normalizeTagName

/** One active note plus the tags attached to it, in display order. */
data class NoteListItem(val note: Note, val tags: List<Tag>)

/**
 * Pure, immutable content for the Notes list.
 *
 * [items] keeps the repository order (active notes, `updatedAt` descending). [visibleItems] applies
 * the AND filter over [effectiveSelectedTagIds] and then ranks the survivors by the lexical query.
 * [filterTags] only contains tags that at least one active note uses, so unused or orphan tags never
 * become filter options. [searchQuery] is the raw query text and [hasSearchTerms] reports whether it
 * tokenizes into at least one searchable term.
 */
data class NoteListContent(
  val items: List<NoteListItem>,
  val visibleItems: List<NoteListItem>,
  val filterTags: List<Tag>,
  val effectiveSelectedTagIds: Set<Long>,
  val searchQuery: String,
  val hasSearchTerms: Boolean,
)

/**
 * Builds the note list, tag chips and filter options in one O(n + m) pass.
 *
 * Filtering is AND: a note is visible when it has every selected tag. Selection is always
 * intersected with the tags currently in use, so a tag that is deleted or no longer attached to an
 * active note cannot silently reappear later. Links whose note is absent from [notes] and links
 * whose tag is absent from [tags] are ignored.
 */
fun buildNoteList(
  notes: List<Note>,
  tags: List<Tag>,
  links: List<NoteTag>,
  selectedTagIds: Set<Long>,
  query: String = "",
): NoteListContent {
  val tagById = tags.associateBy { it.id }
  val linksByNoteId = links.groupBy { it.noteId }

  val tagIdsByNoteId = HashMap<Long, Set<Long>>(notes.size)
  val items =
    notes.map { note ->
      val noteTags =
        linksByNoteId[note.id]
          .orEmpty()
          .mapNotNull { link -> tagById[link.tagId] }
          .distinctBy { tag -> tag.id }
          .sortedWith(TAG_DISPLAY_ORDER)
      tagIdsByNoteId[note.id] = noteTags.mapTo(HashSet()) { tag -> tag.id }
      NoteListItem(note = note, tags = noteTags)
    }

  val filterTags =
    items
      .flatMap { item -> item.tags }
      .distinctBy { tag -> tag.id }
      .sortedWith(TAG_DISPLAY_ORDER)
  val filterTagIds = filterTags.mapTo(HashSet()) { tag -> tag.id }
  val effectiveSelectedTagIds = selectedTagIds.filterTo(HashSet()) { id -> id in filterTagIds }

  val tagFilteredItems =
    if (effectiveSelectedTagIds.isEmpty()) {
      items
    } else {
      items.filter { item ->
        val itemTagIds = tagIdsByNoteId[item.note.id].orEmpty()
        effectiveSelectedTagIds.all { id -> id in itemTagIds }
      }
    }
  val visibleItems = NoteSearch.rank(tagFilteredItems, query)

  return NoteListContent(
    items = items,
    visibleItems = visibleItems,
    filterTags = filterTags,
    effectiveSelectedTagIds = effectiveSelectedTagIds,
    searchQuery = query,
    hasSearchTerms = NoteSearch.hasSearchTerms(query),
  )
}

/** Case-insensitive display order, matching the repository order for tags. */
private val TAG_DISPLAY_ORDER: Comparator<Tag> =
  compareBy<Tag> { tag -> normalizeTagName(tag.name) }.thenBy { tag -> tag.id }
