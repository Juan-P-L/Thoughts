package com.thoughts.app.ui.transform

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.transform.TransformPreset

/** Localized label for a preset. */
@StringRes
fun TransformPreset.labelRes(): Int =
  when (this) {
    TransformPreset.SUMMARIZE -> R.string.transform_preset_summarize
    TransformPreset.KEY_INSIGHTS -> R.string.transform_preset_key_insights
    TransformPreset.ACTION_ITEMS -> R.string.transform_preset_action_items
    TransformPreset.TIMELINE -> R.string.transform_preset_timeline
    TransformPreset.GENERATE_NOTE -> R.string.transform_preset_generate_note
  }

/**
 * Horizontally scrollable single-choice preset chips.
 *
 * Selected chips use the DESIGN.md AI tertiary pair plus an explicit check icon, so selection is
 * never color-only. Labels stay single-line with ellipsis; the full label remains in the chip's
 * semantics. The row is a plain `Row`, not a lazy list, because there are exactly five presets.
 */
@Composable
fun TransformPresetRow(
  selectedPreset: TransformPreset,
  onSelectPreset: (TransformPreset) -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(
    modifier =
      modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState())
        .testTag("transform_preset_row"),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    TransformPreset.entries.forEach { preset ->
      val selected = preset == selectedPreset
      FilterChip(
        selected = selected,
        onClick = { onSelectPreset(preset) },
        label = {
          Text(
            text = stringResource(preset.labelRes()),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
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
            labelColor = MaterialTheme.colorScheme.tertiary,
            iconColor = MaterialTheme.colorScheme.tertiary,
            selectedContainerColor = MaterialTheme.colorScheme.tertiary,
            selectedLabelColor = MaterialTheme.colorScheme.onTertiary,
            selectedLeadingIconColor = MaterialTheme.colorScheme.onTertiary,
          ),
        modifier =
          Modifier.testTag("transform_preset_chip").semantics(mergeDescendants = true) {},
      )
    }
  }
}

/**
 * Informational "On-device" badge. It uses the DESIGN.md AI badge tokens and does not claim model
 * readiness; readiness belongs to `ai-readiness-states`.
 */
@Composable
fun TransformOnDeviceBadge(modifier: Modifier = Modifier) {
  Surface(
    modifier = modifier.testTag("transform_on_device"),
    shape = CircleShape,
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor = MaterialTheme.colorScheme.tertiary,
  ) {
    Text(
      text = stringResource(R.string.transform_on_device),
      style = MaterialTheme.typography.labelMedium,
      maxLines = 1,
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
    )
  }
}
