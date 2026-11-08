package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.model.Tag

/**
 * Horizontally scrollable AND filter chips above the Notes list.
 *
 * Selected chips use the emerald primary-container pair plus an explicit check icon, so selection is
 * never color-only. Unselected chips use the DESIGN.md surface-container-high fill. Long names
 * ellipsize visually while the full name stays in the chip's semantics.
 */
@Composable
fun TagFilterRow(
  tags: List<Tag>,
  selectedTagIds: Set<Long>,
  onToggleTag: (Long) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth().testTag("tag_filter_row"),
    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    items(items = tags, key = { tag -> tag.id }, contentType = { "tag_filter" }) { tag ->
      val selected = tag.id in selectedTagIds
      FilterChip(
        selected = selected,
        onClick = { onToggleTag(tag.id) },
        label = {
          Text(text = tag.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
        },
        leadingIcon =
          if (selected) {
            {
              Icon(
                painter = painterResource(R.drawable.ic_check),
                contentDescription = null,
                modifier = Modifier.size(FilterChipDefaults.IconSize),
              )
            }
          } else {
            null
          },
        colors =
          FilterChipDefaults.filterChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
        modifier =
          Modifier.widthIn(max = 200.dp)
            .testTag("tag_filter_chip")
            .semantics(mergeDescendants = true) {},
      )
    }
  }
}
