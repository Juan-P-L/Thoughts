package com.thoughts.app.ui.transform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.transform.TransformPreset

/**
 * Nested Transform prompt handoff summary.
 *
 * This slice stops at the handoff: the screen shows the selected-note count and preset label from
 * the typed route arguments and nothing else. It never loads notes, constructs a prompt, calls a
 * model, streams, or saves. Unknown/stale preset ids resolve to the default preset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransformPromptScreen(
  sourceNoteIds: List<Long>,
  presetId: String,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val preset = TransformPreset.fromId(presetId) ?: TransformPreset.DEFAULT

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("transform_prompt_screen"),
    contentWindowInsets = WindowInsets(0.dp),
    topBar = {
      TopAppBar(
        title = { Text(text = stringResource(R.string.transform_prompt_title)) },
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
        Modifier.fillMaxSize().padding(innerPadding).padding(start = 16.dp, top = 16.dp, end = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
      ) {
        Column(
          modifier = Modifier.fillMaxWidth().padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text =
              pluralStringResource(
                R.plurals.transform_selected_count,
                sourceNoteIds.size,
                sourceNoteIds.size,
              ),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag("transform_prompt_context"),
          )
          Text(
            text =
              stringResource(
                R.string.transform_prompt_preset,
                stringResource(preset.labelRes()),
              ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.testTag("transform_prompt_preset"),
          )
        }
      }
      Text(
        text = stringResource(R.string.transform_prompt_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}
