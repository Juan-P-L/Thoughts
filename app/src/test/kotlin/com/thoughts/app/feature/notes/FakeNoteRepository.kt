package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.repository.NoteRepository
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapConcat
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.update

/** In-memory [NoteRepository] for ViewModel tests. */
class FakeNoteRepository : NoteRepository {
  private val notes = MutableStateFlow<List<Note>>(emptyList())
  private val revisions = MutableStateFlow(0L)
  private var nextId = 1L

  var failUpdates: Boolean = false
  var updateGate: CompletableDeferred<Unit>? = null

  /** Index states written through the compare-and-set surface, in order. */
  val recordedIndexStates: MutableList<IndexState> = mutableListOf()

  override suspend fun create(note: Note): Note {
    val created = note.copy(id = nextId++)
    notes.update { it + created }
    invalidate()
    return created
  }

  override suspend fun update(note: Note): Note {
    if (failUpdates) throw IllegalStateException("update failed")
    updateGate?.await()
    notes.update { all -> all.map { if (it.id == note.id) note else it } }
    invalidate()
    return note
  }

  override suspend fun get(id: Long): Note? = notes.value.firstOrNull { it.id == id }

  override suspend fun getByIds(ids: List<Long>): List<Note> {
    if (ids.isEmpty()) return emptyList()
    val wanted = ids.toSet()
    return notes.value.filter { it.id in wanted }
  }

  override suspend fun setIndexStateIfBodyUnchanged(
    id: Long,
    expectedBodyMarkdown: String,
    indexState: IndexState,
  ): Note? {
    val current = notes.value.firstOrNull { it.id == id } ?: return null
    if (current.deletedAt != null) return null
    if (current.bodyMarkdown != expectedBodyMarkdown) return null
    val updated = current.copy(indexState = indexState)
    notes.update { all -> all.map { if (it.id == id) updated else it } }
    recordedIndexStates.add(indexState)
    invalidate()
    return updated
  }

  override suspend fun listActive(): List<Note> = activeNotes()

  @OptIn(ExperimentalCoroutinesApi::class)
  override fun observeActive(): Flow<List<Note>> =
    revisions
      .flatMapConcat { flow { emit(activeNotes()) } }
      .distinctUntilChanged()

  override suspend fun softDelete(id: Long, deletedAt: Long): Boolean {
    if (notes.value.none { it.id == id }) return false
    notes.update { all -> all.map { if (it.id == id) it.copy(deletedAt = deletedAt) else it } }
    invalidate()
    return true
  }

  override suspend fun restore(id: Long): Boolean {
    if (notes.value.none { it.id == id }) return false
    notes.update { all -> all.map { if (it.id == id) it.copy(deletedAt = null) else it } }
    invalidate()
    return true
  }

  override suspend fun purge(id: Long): Boolean {
    if (notes.value.none { it.id == id }) return false
    notes.update { all -> all.filterNot { it.id == id } }
    invalidate()
    return true
  }

  override suspend fun purgeDeletedBefore(cutoffMillis: Long): Int {
    val doomed = notes.value.filter { it.deletedAt?.let { deletedAt -> deletedAt < cutoffMillis } == true }
    if (doomed.isNotEmpty()) {
      notes.update { all -> all.filterNot { note -> doomed.any { it.id == note.id } } }
      invalidate()
    }
    return doomed.size
  }

  private fun activeNotes(): List<Note> =
    notes.value.filter { it.deletedAt == null }.sortedByDescending { it.updatedAt }

  private fun invalidate() {
    revisions.update { it + 1 }
  }
}
