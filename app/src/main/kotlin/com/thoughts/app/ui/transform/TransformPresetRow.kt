package com.thoughts.app.ui.transform

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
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
