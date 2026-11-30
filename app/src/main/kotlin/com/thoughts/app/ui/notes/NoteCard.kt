package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.notes.NoteListItem

/**
 * DESIGN.md note card: surface-container fill, 24 dp radius, title, two-line excerpt, up to three
 * display-only tag labels (with a `+N` overflow label), relative update time and a delete action.
 * "Untitled" and "No text yet" are display fallbacks only.
 */
@Composable
fun NoteCard(
  item: NoteListItem,
  nowMillis: Long,
  onOpen: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val note = item.note
  val title = note.title.ifBlank { stringResource(R.string.note_untitled) }
  val excerpt =
    note.bodyMarkdown.trim().replace(WHITESPACE, " ").ifBlank { stringResource(R.string.note_no_text) }
  val updatedLabel = relativeTimeLabel(nowMillis = nowMillis, timestampMillis = note.updatedAt)
  val visibleTags = item.tags.take(MAX_CARD_TAGS)
  val hiddenTagCount = item.tags.size - visibleTags.size

  Surface(
    onClick = onOpen,
    modifier = modifier.fillMaxWidth().testTag("note_card"),
    shape = MaterialTheme.shapes.large,
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 16.dp, end = 4.dp),
      verticalAlignment = Alignment.Top,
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
                modifier = Modifier.weight(1f, fill = false).testTag("note_card_tag"),
              )
            }
            if (hiddenTagCount > 0) {
              TagLabel(
                name = stringResource(R.string.notes_more_tags, hiddenTagCount),
                modifier = Modifier.testTag("note_card_more_tags"),
              )
            }
          }
        }
        Text(
          text = updatedLabel,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      IconButton(onClick = onDelete, modifier = Modifier.testTag("note_delete")) {
        Icon(
          painter = painterResource(R.drawable.ic_delete),
          contentDescription = stringResource(R.string.note_delete_named, title),
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun relativeTimeLabel(nowMillis: Long, timestampMillis: Long): String {
  val relative = relativeTime(nowMillis = nowMillis, thenMillis = timestampMillis)
  return when (relative.unit) {
    RelativeTimeUnit.JUST_NOW -> stringResource(R.string.relative_just_now)
    RelativeTimeUnit.MINUTES ->
      pluralStringResource(R.plurals.relative_minutes_ago, relative.amount.toInt(), relative.amount)
    RelativeTimeUnit.HOURS ->
      pluralStringResource(R.plurals.relative_hours_ago, relative.amount.toInt(), relative.amount)
    RelativeTimeUnit.DAYS ->
      pluralStringResource(R.plurals.relative_days_ago, relative.amount.toInt(), relative.amount)
  }
}

private const val MAX_CARD_TAGS = 3

private val WHITESPACE = Regex("\\s+")
