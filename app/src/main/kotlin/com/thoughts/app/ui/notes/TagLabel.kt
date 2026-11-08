package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * DESIGN.md tag chip: surface-container-high fill, on-surface-variant text, 32 dp visual minimum
 * height (not a fixed height, so font scaling does not clip) and a single line with ellipsis. It is
 * display-only: card tags never filter or open anything.
 */
@Composable
fun TagLabel(name: String, modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier.heightIn(min = 32.dp).semantics(mergeDescendants = true) {},
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
  ) {
    Text(
      text = name,
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
    )
  }
}
