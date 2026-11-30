package com.thoughts.app.ui.transform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import com.thoughts.app.feature.ai.AiGateState
import com.thoughts.app.feature.transform.TransformSelectionUiState
import com.thoughts.app.ui.ai.AiSetupGate

/**
 * Stateless Transform note picker.
 *
 * The destination `Scaffold` uses `contentWindowInsets = WindowInsets(0.dp)` so the shell keeps
 * ownership of the navigation-bar inset; the sticky action bar therefore sits above the shell bottom
 * bar without a second bottom inset. A fixed header keeps the summarize label and select-all actions
 * visible while the note list scrolls. Empty-state precedence is loading, no active notes, then the
 * list. The AI gate sits between the top app bar and the selection header and disappears only at `Warm`.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TransformScreen(
  state: TransformSelectionUiState,
  gate: AiGateState,
  onToggleNote: (Long) -> Unit,
  onSelectAll: () -> Unit,
  onDeselectAll: () -> Unit,
  onTransform: () -> Unit,
  onOpenAiSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("transform_screen"),
    contentWindowInsets = WindowInsets(0.dp),
    topBar = { TopAppBar(title = { Text(text = stringResource(R.string.transform_title)) }) },
    bottomBar = {
      TransformActionBar(state = state, gate = gate, onTransform = onTransform)
    },
  ) { innerPadding ->
    // Apply the Scaffold insets once and consume them, so the LazyColumn only needs horizontal and
    // bottom content padding and the top app bar inset is not applied twice.
    Column(
      modifier =
        Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    ) {
      AiSetupGate(
        gate = gate,
        onOpenSetup = onOpenAiSetup,
        onRetryEngine = onRetryEngine,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
      )
      TransformHeader(
        state = state,
        onSelectAll = onSelectAll,
        onDeselectAll = onDeselectAll,
      )
      when {
        state.isLoading -> {
          Column(
            modifier = Modifier.weight(1f).fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator()
            Spacer(modifier = Modifier.size(12.dp))
            Text(
              text = stringResource(R.string.transform_loading),
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.testTag("transform_loading"),
            )
          }
        }

        state.notes.isEmpty() -> {
          Column(
            modifier =
              Modifier.weight(1f)
                .fillMaxSize()
                .padding(start = 24.dp, top = 32.dp, end = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = stringResource(R.string.transform_empty_title),
              style = MaterialTheme.typography.headlineMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.testTag("transform_empty_title"),
            )
            Text(
              text = stringResource(R.string.transform_empty_body),
              style = MaterialTheme.typography.bodyLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        else -> {
          LazyColumn(
            modifier = Modifier.weight(1f).fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(
              items = state.notes,
              key = { item -> item.note.id },
              contentType = { "transform_note_row" },
            ) { item ->
              SelectableNoteRow(
                item = item,
                selected = item.note.id in state.selectedNoteIds,
                onToggle = { onToggleNote(item.note.id) },
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TransformHeader(
  state: TransformSelectionUiState,
  onSelectAll: () -> Unit,
  onDeselectAll: () -> Unit,
) {
  Column(
    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
      Text(
        text = stringResource(R.string.transform_preset_summarize),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      TransformOnDeviceBadge()
    }
    // Persistent, non-dismissible guidance under the Summarize row: other-language notes stay
    // selectable and are still summarized, but may reduce accuracy. No dialog, exclusion or
    // dismiss control.
    Text(
      text = stringResource(R.string.transform_language_guidance),
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.testTag("transform_language_guidance"),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
      TextButton(
        onClick = onSelectAll,
        enabled = state.notes.isNotEmpty() && !state.allSelected,
        modifier = Modifier.testTag("transform_select_all"),
      ) {
        Text(text = stringResource(R.string.transform_select_all))
      }
      TextButton(
        onClick = onDeselectAll,
        enabled = state.selectedCount > 0,
        modifier = Modifier.testTag("transform_deselect_all"),
      ) {
        Text(text = stringResource(R.string.transform_deselect_all))
      }
    }
  }
}

/**
 * Sticky action dock: a stacked selected-count label and a full-width 48 dp AI action. The action is
 * disabled at zero and uses the DESIGN.md tertiary pair; disabled colors stay on-palette.
 */
@Composable
private fun TransformActionBar(
  state: TransformSelectionUiState,
  gate: AiGateState,
  onTransform: () -> Unit,
) {
  Surface(color = MaterialTheme.colorScheme.surface) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Text(
        text =
          pluralStringResource(
            R.plurals.transform_selected_count,
            state.selectedCount,
            state.selectedCount,
          ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("transform_selected_count"),
      )
      Button(
        onClick = onTransform,
        enabled = state.canTransform && gate.actionEnabled,
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("transform_action"),
        shape = CircleShape,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.tertiary,
            contentColor = MaterialTheme.colorScheme.onTertiary,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
          ),
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_transform),
          contentDescription = null,
          modifier = Modifier.size(ButtonDefaults.IconSize),
        )
        Spacer(modifier = Modifier.width(ButtonDefaults.IconSpacing))
        Text(
          text =
            if (gate.isWarming) {
              stringResource(R.string.ai_setup_state_warming)
            } else {
              stringResource(R.string.transform_action, state.selectedCount)
            },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
