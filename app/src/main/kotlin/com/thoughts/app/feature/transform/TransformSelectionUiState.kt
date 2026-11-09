package com.thoughts.app.feature.transform

import com.thoughts.app.feature.notes.NoteListItem

/**
 * Ephemeral state for the Transform note picker.
 *
 * [selectedNoteIds] is always intersected with the notes currently listed, so a note deleted or
 * purged by another writer disappears from the count and the action. Neither the selection nor the
 * preset is persisted: the Transform `NavEntry` owns this ViewModel, so they survive tab switches,
 * the prompt push/pop and activity recreation, but a process restart starts empty with Summarize.
 */
data class TransformSelectionUiState(
  val notes: List<NoteListItem> = emptyList(),
  val selectedNoteIds: Set<Long> = emptySet(),
  val preset: TransformPreset = TransformPreset.DEFAULT,
  val isLoading: Boolean = true,
) {
  val selectedCount: Int
    get() = selectedNoteIds.size

  val canTransform: Boolean
    get() = selectedCount > 0

  val allSelected: Boolean
    get() = notes.isNotEmpty() && notes.all { item -> item.note.id in selectedNoteIds }
}

/**
 * The typed handoff to the Transform prompt route.
 *
 * [sourceNoteIds] are ids only, in rendered list order, so the route stays small and bundle-friendly.
 * [presetId] is the stable [TransformPreset.id]; later AI features map it to an `AiJob` action and
 * resolve the ids against the repository.
 */
data class TransformHandoff(val sourceNoteIds: List<Long>, val presetId: String)
