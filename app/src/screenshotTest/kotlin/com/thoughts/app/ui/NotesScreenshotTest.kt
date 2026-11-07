package com.thoughts.app.ui

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.text.input.TextFieldValue
import com.android.tools.screenshot.PreviewTest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.notes.NoteEditorUiState
import com.thoughts.app.feature.notes.NotesUiState
import com.thoughts.app.feature.notes.SaveStatus
import com.thoughts.app.ui.notes.NoteEditorScreen
import com.thoughts.app.ui.notes.NotesScreen
import com.thoughts.app.ui.theme.ThoughtsTheme

private const val PREVIEW_WIDTH_DP = 400
private const val PREVIEW_HEIGHT_DP = 800
private const val NOW = 1_700_000_000_000L

private val populatedNotes =
  listOf(
    note(
      id = 1,
      title = "Groceries",
      body = "- Milk\n- Eggs\n- Coffee beans",
      minutesAgo = 2,
    ),
    note(
      id = 2,
      title = "Weekend ideas",
      body = "Book a train to the coast, pack light, and take the camera.",
      minutesAgo = 95,
    ),
    note(
      id = 3,
      title = "",
      body = "",
      minutesAgo = 60 * 24 * 3,
    ),
  )

@PreviewTest
@Preview(
  name = "notes-populated-light",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_NO,
)
@Composable
fun NotesPopulatedLightPreview() {
  NotesPreview(darkTheme = false, state = NotesUiState(notes = populatedNotes, isLoading = false))
}

@PreviewTest
@Preview(
  name = "notes-populated-dark",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun NotesPopulatedDarkPreview() {
  NotesPreview(darkTheme = true, state = NotesUiState(notes = populatedNotes, isLoading = false))
}

@PreviewTest
@Preview(
  name = "notes-empty",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun NotesEmptyPreview() {
  NotesPreview(darkTheme = false, state = NotesUiState(isLoading = false))
}

@PreviewTest
@Preview(
  name = "notes-320dp-1-3x",
  showBackground = true,
  widthDp = 320,
  heightDp = 640,
  fontScale = 1.3f,
)
@Composable
fun NotesNarrowLargeFontPreview() {
  NotesPreview(darkTheme = false, state = NotesUiState(notes = populatedNotes, isLoading = false))
}

@Composable
private fun NotesPreview(darkTheme: Boolean, state: NotesUiState) {
  ThoughtsTheme(darkTheme = darkTheme) {
    NotesScreen(
      state = state,
      onOpenSettings = {},
      onCreateNote = {},
      onOpenNote = {},
      onDeleteNote = {},
      onUndoDelete = {},
      onPendingDeleteDismissed = {},
      nowMillis = NOW,
    )
  }
}

@PreviewTest
@Preview(
  name = "editor-light",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_NO,
)
@Composable
fun EditorLightPreview() {
  EditorPreview(darkTheme = false, state = editorState())
}

@PreviewTest
@Preview(
  name = "editor-dark",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
  uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
fun EditorDarkPreview() {
  EditorPreview(darkTheme = true, state = editorState())
}

@PreviewTest
@Preview(
  name = "editor-preview",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun EditorPreviewModePreview() {
  EditorPreview(darkTheme = false, state = editorState(isPreview = true))
}

@PreviewTest
@Preview(
  name = "editor-markdown-showcase",
  showBackground = true,
  widthDp = PREVIEW_WIDTH_DP,
  heightDp = PREVIEW_HEIGHT_DP,
)
@Composable
fun EditorMarkdownShowcasePreview() {
  EditorPreview(
    darkTheme = false,
    state =
      editorState(
        isPreview = true,
        title = "Markdown showcase",
        body = MARKDOWN_SHOWCASE,
      ),
  )
}

@Composable
private fun EditorPreview(darkTheme: Boolean, state: NoteEditorUiState) {
  ThoughtsTheme(darkTheme = darkTheme) {
    NoteEditorScreen(
      state = state,
      onBack = {},
      onTitleChange = {},
      onBodyChange = {},
      onTogglePreview = {},
      onFormat = {},
    )
  }
}

private fun editorState(
  isPreview: Boolean = false,
  title: String = "Weekend ideas",
  body: String = "Book a train to the coast.\n\n- Pack light\n- Take the camera",
): NoteEditorUiState =
  NoteEditorUiState(
    noteId = 1,
    isLoading = false,
    title = TextFieldValue(title),
    body = TextFieldValue(body),
    isPreview = isPreview,
    saveStatus = SaveStatus.SAVED,
    lastSavedAt = NOW,
  )

private fun note(id: Long, title: String, body: String, minutesAgo: Int): Note =
  Note(
    id = id,
    title = title,
    bodyMarkdown = body,
    origin = NoteOrigin.USER,
    createdAt = NOW - minutesAgo * 60_000L,
    updatedAt = NOW - minutesAgo * 60_000L,
    indexState = IndexState.NOT_INDEXED,
  )

private val MARKDOWN_SHOWCASE =
  """
  # Markdown showcase

  This paragraph has **bold**, *italic*, and `inline code`.

  ## Lists

  - First bullet
  - Second bullet

  1. First step
  2. Second step

  ### Checklist

  - [x] Written
  - [ ] Reviewed

  A [link](https://example.com) stays readable text.

  ```kotlin
  val note = "local only"
  ```
  """.trimIndent()
