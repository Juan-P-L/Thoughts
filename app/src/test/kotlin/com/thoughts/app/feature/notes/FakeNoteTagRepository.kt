package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.normalizeTagName
import com.thoughts.app.domain.repository.NoteTagRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** In-memory [NoteTagRepository] for ViewModel tests. */
class FakeNoteTagRepository(private val tags: FakeTagRepository) : NoteTagRepository {
  private val links = MutableStateFlow<List<NoteTag>>(emptyList())
  private val revisions = MutableStateFlow(0L)
  private var nextId = 1L

  var failAdds: Boolean = false
  var failRemoves: Boolean = false
  var addGate: CompletableDeferred<Unit>? = null
  var removeGate: CompletableDeferred<Unit>? = null

  override suspend fun add(noteId: Long, tagId: Long, createdAt: Long): NoteTag {
    if (failAdds) throw IllegalStateException("add failed")
    addGate?.await()
    links.value.firstOrNull { it.noteId == noteId && it.tagId == tagId }?.let { existing ->
      return existing
    }
    val created = NoteTag(id = nextId++, noteId = noteId, tagId = tagId, createdAt = createdAt)
    links.update { it + created }
    invalidate()
    return created
  }

  override suspend fun remove(noteId: Long, tagId: Long): Boolean {
    if (failRemoves) throw IllegalStateException("remove failed")
    removeGate?.await()
    val keys = links.value.filter { it.noteId == noteId && it.tagId == tagId }
    if (keys.isEmpty()) return false
    links.update { all -> all.filterNot { it.noteId == noteId && it.tagId == tagId } }
    invalidate()
    return true
  }

  override suspend fun tagsForNote(noteId: Long): List<Tag> =
    links.value
      .filter { it.noteId == noteId }
      .mapNotNull { link -> tags.get(link.tagId) }
      .distinctBy { it.id }
      .sortedWith(
        compareBy<Tag> { tag -> normalizeTagName(tag.name) }.thenBy { tag -> tag.id },
      )

  override suspend fun noteIdsForTag(tagId: Long): List<Long> =
    links.value.filter { it.tagId == tagId }.map { it.noteId }.distinct()

  override suspend fun deleteForNote(noteId: Long) {
    val removed = links.value.any { it.noteId == noteId }
    if (removed) {
      links.update { all -> all.filterNot { it.noteId == noteId } }
      invalidate()
    }
  }

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeAll(): Flow<List<NoteTag>> =
    revisions
      .flatMapConcat { flow { emit(sortedLinks()) } }
      .distinctUntilChanged()

  private fun sortedLinks(): List<NoteTag> =
    links.value.sortedWith(compareBy<NoteTag> { it.noteId }.thenBy { it.tagId })

  private fun invalidate() {
    revisions.update { it + 1 }
  }
}
