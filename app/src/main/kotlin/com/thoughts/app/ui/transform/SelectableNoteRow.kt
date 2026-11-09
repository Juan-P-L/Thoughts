package com.thoughts.app.ui.transform

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.notes.NoteListItem
import com.thoughts.app.ui.notes.TagLabel

private const val MAX_ROW_TAGS = 3

private val WHITESPACE = Regex("\\s+")

/**
 * Selectable DESIGN.md note card for the Transform picker.
 *
 * The whole row is one toggleable target with merged semantics and `Role.Checkbox`, so TalkBack
 * reads title, excerpt, tags and checked state as a single item. A selected row pairs a `primary`
 * border with a checked `Checkbox`; selection is never conveyed by color alone. The checkbox is
 * display-only (`onCheckedChange = null`) because the row owns the toggle.
 */
@Composable
fun SelectableNoteRow(
  item: NoteListItem,
  selected: Boolean,
  onToggle: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val note = item.note
  val title = note.title.ifBlank { stringResource(R.string.note_untitled) }
  val excerpt =
    note.bodyMarkdown.trim().replace(WHITESPACE, " ").ifBlank { stringResource(R.string.note_no_text) }
  val visibleTags = item.tags.take(MAX_ROW_TAGS)
  val hiddenTagCount = item.tags.size - visibleTags.size

  Surface(
    modifier =
      modifier
        .fillMaxWidth()
        .heightIn(min = 72.dp)
        .toggleable(value = selected, role = Role.Checkbox, onValueChange = { onToggle() })
        .semantics(mergeDescendants = true) {}
        .testTag("transform_note_row"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
    border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
  ) {
    Row(
      modifier = Modifier.padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = excerpt,
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
        if (item.tags.isNotEmpty()) {
          Row(
            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            visibleTags.forEach { tag ->
              TagLabel(
                name = tag.name,
                modifier = Modifier.weight(1f, fill = false).testTag("transform_note_tag"),
              )
            }
            if (hiddenTagCount > 0) {
              TagLabel(name = stringResource(R.string.notes_more_tags, hiddenTagCount))
            }
          }
        }
      }
      Checkbox(checked = selected, onCheckedChange = null)
    }
  }
}
