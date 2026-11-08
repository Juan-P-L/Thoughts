package com.thoughts.app.feature.notes

import androidx.compose.ui.text.input.TextFieldValue
import com.thoughts.app.domain.model.Tag

/** Autosave lifecycle for the editor status row. */
enum class SaveStatus {
  IDLE,
  UNSAVED,
  SAVING,
  SAVED,
  ERROR,
}

/** Immutable state rendered by [com.thoughts.app.ui.notes.NoteEditorScreen]. */
data class NoteEditorUiState(
  val noteId: Long,
  val isLoading: Boolean = true,
  val isMissing: Boolean = false,
  val title: TextFieldValue = TextFieldValue(),
  val body: TextFieldValue = TextFieldValue(),
  val tags: List<Tag> = emptyList(),
  val tagInput: String = "",
  val isTagBusy: Boolean = false,
  val tagError: Boolean = false,
  val isPreview: Boolean = false,
  val saveStatus: SaveStatus = SaveStatus.IDLE,
  val lastSavedAt: Long? = null,
)

/** Counts whitespace-separated words; blank text has zero words. */
fun wordCount(text: String): Int = text.trim().split(WHITESPACE).count { it.isNotBlank() }

private val WHITESPACE = Regex("\\s+")
