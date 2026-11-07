package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.notes.NoteEditorUiState
import com.thoughts.app.feature.notes.SaveStatus
import com.thoughts.app.feature.notes.wordCount
import com.thoughts.app.ui.notes.markdown.MarkdownFormat
import com.thoughts.app.ui.notes.markdown.MarkdownPreview

/**
 * Full-screen editor. Stateless: the stateful [NoteEditorRoute] flushes on back and ON_STOP.
 *
 * Insets: the Scaffold consumes `WindowInsets.safeDrawing`, so the content padding already includes
 * the IME while it is visible. The formatting toolbar sits inside that padded content, which keeps it
 * above the keyboard and the navigation bar without a second inset modifier.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
  state: NoteEditorUiState,
  onBack: () -> Unit,
  onTitleChange: (TextFieldValue) -> Unit,
  onBodyChange: (TextFieldValue) -> Unit,
  onTogglePreview: (Boolean) -> Unit,
  onFormat: (MarkdownFormat) -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("note_editor_screen"),
    // Single-inset rule: the Scaffold passes safeDrawing (system bars + cutout + IME) to the content
    // column; the pinned top bar handles the status bar. Do not add safeDrawingPadding or imePadding
    // on top of this.
    contentWindowInsets = WindowInsets.safeDrawing,
    topBar = {
      TopAppBar(
        title = { Text(text = stringResource(R.string.note_editor_title)) },
        navigationIcon = {
          IconButton(onClick = onBack) {
            Icon(
              painter = painterResource(R.drawable.ic_arrow_back),
              contentDescription = stringResource(R.string.action_back),
            )
          }
        },
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    ) {
      when {
        state.isLoading -> {
          Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
              text = stringResource(R.string.notes_loading),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        state.isMissing -> {
          Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Text(
              text = stringResource(R.string.note_editor_missing),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 24.dp),
            )
          }
        }

        state.isPreview -> {
          MarkdownPreview(
            text = state.body.text,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("note_editor_preview"),
          )
        }

        else -> {
          TitleField(value = state.title, onValueChange = onTitleChange)
          BodyField(value = state.body, onValueChange = onBodyChange)
        }
      }

      StatusRow(state = state)
      FormattingToolbar(
        isPreview = state.isPreview,
        onTogglePreview = { onTogglePreview(!state.isPreview) },
        onFormat = onFormat,
      )
    }
  }
}

@Composable
private fun TitleField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit) {
  BasicTextField(
    value = value,
    onValueChange = onValueChange,
    modifier =
      Modifier.fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 8.dp)
        .testTag("note_editor_title"),
    textStyle =
      MaterialTheme.typography.titleLarge.copy(color = MaterialTheme.colorScheme.onSurface),
    singleLine = true,
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    decorationBox = { innerTextField ->
      if (value.text.isEmpty()) {
        Text(
          text = stringResource(R.string.note_editor_title_hint),
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      innerTextField()
    },
  )
}

@Composable
private fun ColumnScope.BodyField(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit) {
  BasicTextField(
    value = value,
    onValueChange = onValueChange,
    modifier =
      Modifier.fillMaxWidth()
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp)
        .testTag("note_editor_body"),
    textStyle =
      MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    decorationBox = { innerTextField ->
      if (value.text.isEmpty()) {
        Text(
          text = stringResource(R.string.note_editor_body_hint),
          style = MaterialTheme.typography.bodyLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      innerTextField()
    },
  )
}

@Composable
private fun StatusRow(state: NoteEditorUiState) {
  val words = wordCount(state.body.text)
  val statusText =
    when (state.saveStatus) {
      SaveStatus.IDLE -> ""
      SaveStatus.UNSAVED -> stringResource(R.string.note_editor_unsaved)
      SaveStatus.SAVING -> stringResource(R.string.note_editor_saving)
      SaveStatus.SAVED -> stringResource(R.string.note_editor_saved)
      SaveStatus.ERROR -> stringResource(R.string.note_editor_save_error)
    }
  val statusColor =
    when (state.saveStatus) {
      SaveStatus.ERROR -> MaterialTheme.colorScheme.error
      SaveStatus.SAVED -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

  Row(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically,
  ) {
    Text(
      text = pluralStringResource(R.plurals.note_editor_word_count, words, words),
      style = MaterialTheme.typography.labelMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Text(
      text = statusText,
      style = MaterialTheme.typography.labelMedium,
      color = statusColor,
      modifier = Modifier.testTag("note_editor_save_status"),
    )
  }
}

@Composable
private fun FormattingToolbar(
  isPreview: Boolean,
  onTogglePreview: () -> Unit,
  onFormat: (MarkdownFormat) -> Unit,
) {
  Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      FormatButton(
        iconRes = R.drawable.ic_format_bold,
        descriptionRes = R.string.format_bold,
        tag = "format_bold",
        enabled = !isPreview,
        onClick = { onFormat(MarkdownFormat.BOLD) },
      )
      FormatButton(
        iconRes = R.drawable.ic_format_italic,
        descriptionRes = R.string.format_italic,
        tag = "format_italic",
        enabled = !isPreview,
        onClick = { onFormat(MarkdownFormat.ITALIC) },
      )
      FormatButton(
        iconRes = R.drawable.ic_format_bullet,
        descriptionRes = R.string.format_bullet,
        tag = "format_bullet",
        enabled = !isPreview,
        onClick = { onFormat(MarkdownFormat.BULLET) },
      )
      FormatButton(
        iconRes = R.drawable.ic_format_checklist,
        descriptionRes = R.string.format_checklist,
        tag = "format_checklist",
        enabled = !isPreview,
        onClick = { onFormat(MarkdownFormat.CHECKLIST) },
      )
      FormatButton(
        iconRes = R.drawable.ic_format_link,
        descriptionRes = R.string.format_link,
        tag = "format_link",
        enabled = !isPreview,
        onClick = { onFormat(MarkdownFormat.LINK) },
      )
      Box(modifier = Modifier.weight(1f))
      IconButton(onClick = onTogglePreview, modifier = Modifier.testTag("note_editor_preview_toggle")) {
        Icon(
          painter =
            painterResource(
              if (isPreview) R.drawable.ic_edit else R.drawable.ic_preview,
            ),
          contentDescription =
            stringResource(
              if (isPreview) R.string.note_editor_edit else R.string.note_editor_preview,
            ),
        )
      }
    }
  }
}

@Composable
private fun FormatButton(
  iconRes: Int,
  descriptionRes: Int,
  tag: String,
  enabled: Boolean,
  onClick: () -> Unit,
) {
  IconButton(
    onClick = onClick,
    enabled = enabled,
    modifier = Modifier.testTag(tag),
  ) {
    Icon(
      painter = painterResource(iconRes),
      contentDescription = stringResource(descriptionRes),
      tint =
        if (enabled) {
          MaterialTheme.colorScheme.onSurfaceVariant
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f)
        },
    )
  }
}
