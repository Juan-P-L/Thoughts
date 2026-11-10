package com.thoughts.app.ui.transform

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.feature.transform.EmptySourcesReason
import com.thoughts.app.feature.transform.TransformPromptPhase
import com.thoughts.app.feature.transform.TransformPromptUiState

/**
 * Stateless summarize result screen.
 *
 * The `Scaffold` uses `contentWindowInsets = WindowInsets(0.dp)` because the root shell owns the
 * navigation-bar inset; the bottom dock therefore must not add `navigationBarsPadding()`. The
 * preview is the only editable surface and is read-only while streaming or after a stop/failure.
 * Only the status and terminal messages are polite live regions, so streamed tokens are never
 * announced one by one.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TransformPromptScreen(
  state: TransformPromptUiState,
  onDraftChange: (String) -> Unit,
  onStop: () -> Unit,
  onSave: () -> Unit,
  onRetry: () -> Unit,
  onDone: () -> Unit,
  onOpenSetup: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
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
    bottomBar = {
      PromptDock(
        state = state,
        onStop = onStop,
        onSave = onSave,
        onRetry = onRetry,
        onDone = onDone,
        onOpenSetup = onOpenSetup,
        onOpenNote = onOpenNote,
        onBack = onBack,
      )
    },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      SummaryContextCard(state = state)
      StatusRow(state = state)
      ErrorText(state = state)
      if (state.isSaved) {
        Text(
          text = stringResource(R.string.summary_saved),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.tertiary,
          modifier =
            Modifier.testTag("summary_saved").semantics { liveRegion = LiveRegionMode.Polite },
        )
      }
      if (state.showsPreview) {
        OutlinedTextField(
          value = state.draftMarkdown,
          onValueChange = onDraftChange,
          readOnly = !state.isEditable,
          label = { Text(text = stringResource(R.string.summary_preview_label)) },
          textStyle = MaterialTheme.typography.bodyLarge,
          modifier =
            Modifier.fillMaxWidth().weight(1f).testTag("summary_preview"),
        )
      } else {
        Spacer(modifier = Modifier.weight(1f))
      }
    }
  }
}

/** Count, preset label and the on-device footer. Legacy tags stay for existing UI tests. */
@Composable
private fun SummaryContextCard(state: TransformPromptUiState) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("summary_context"),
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
            state.sourceCount,
            state.sourceCount,
          ),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("transform_prompt_context"),
      )
      Text(
        text =
          stringResource(
            R.string.transform_prompt_preset,
            stringResource(state.preset.labelRes()),
          ),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.tertiary,
        modifier = Modifier.testTag("transform_prompt_preset"),
      )
      Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(
            painter = painterResource(R.drawable.ic_transform),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = stringResource(R.string.summary_on_device),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.tertiary,
          )
        }
      }
    }
  }
}

/** Preparing/part/writing status or the stopped notice; empty otherwise. */
@Composable
private fun StatusRow(state: TransformPromptUiState) {
  val inProgress =
    state.phase == TransformPromptPhase.PREPARING ||
      state.phase == TransformPromptPhase.SUMMARIZING_PART ||
      state.phase == TransformPromptPhase.WRITING_FINAL
  val status =
    when (state.phase) {
      TransformPromptPhase.PREPARING -> stringResource(R.string.summary_status_preparing)
      TransformPromptPhase.SUMMARIZING_PART ->
        stringResource(
          R.string.summary_status_part,
          state.completedParts,
          state.totalParts,
        )
      TransformPromptPhase.WRITING_FINAL -> stringResource(R.string.summary_status_writing)
      TransformPromptPhase.CANCELLED -> stringResource(R.string.summary_stopped)
      else -> null
    } ?: return

  Row(
    modifier =
      Modifier.fillMaxWidth()
        .testTag("summary_status")
        .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    if (inProgress) {
      CircularProgressIndicator(modifier = Modifier.size(20.dp))
    }
    Text(
      text = status,
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
private fun ErrorText(state: TransformPromptUiState) {
  val message =
    when {
      state.phase == TransformPromptPhase.UNSUPPORTED_PRESET ->
        stringResource(R.string.summary_unsupported_preset)
      state.phase == TransformPromptPhase.EMPTY_SOURCES ->
        when (state.emptyReason) {
          EmptySourcesReason.NO_CONTENT -> stringResource(R.string.summary_error_empty)
          else -> stringResource(R.string.summary_error_missing)
        }
      state.phase == TransformPromptPhase.FAILED ->
        when (state.failure) {
          SummaryFailure.MODEL_UNAVAILABLE -> stringResource(R.string.summary_error_engine)
          SummaryFailure.NO_CONTENT -> stringResource(R.string.summary_error_empty)
          else -> stringResource(R.string.summary_error_generation)
        }
      else -> null
    } ?: return

  Text(
    text = message,
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.error,
    modifier =
      Modifier.fillMaxWidth().testTag("summary_error").semantics {
        liveRegion = LiveRegionMode.Polite
      },
  )
}

/**
 * Bottom dock. One primary action per phase, with a secondary text action where the spec requires
 * it. Every tap target is at least 48 dp, and the surfaces use the AI tertiary pair for the primary
 * action.
 */
@Composable
private fun PromptDock(
  state: TransformPromptUiState,
  onStop: () -> Unit,
  onSave: () -> Unit,
  onRetry: () -> Unit,
  onDone: () -> Unit,
  onOpenSetup: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onBack: () -> Unit,
) {
  Surface(color = MaterialTheme.colorScheme.surface) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      when (state.phase) {
        TransformPromptPhase.PREPARING,
        TransformPromptPhase.SUMMARIZING_PART,
        TransformPromptPhase.WRITING_FINAL ->
          PrimaryButton(
            text = stringResource(R.string.summary_stop),
            onClick = onStop,
            tag = "summary_stop",
            modifier = Modifier.fillMaxWidth(),
          )

        TransformPromptPhase.COMPLETED ->
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
              text = stringResource(R.string.summary_save),
              onClick = onSave,
              tag = "summary_save",
              enabled = state.canSave,
              modifier = Modifier.weight(1f),
            )
            SecondaryButton(
              text = stringResource(R.string.summary_discard),
              onClick = onBack,
              tag = "summary_discard",
            )
          }

        TransformPromptPhase.CANCELLED,
        TransformPromptPhase.FAILED -> {
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
              text = stringResource(R.string.summary_retry),
              onClick = onRetry,
              tag = "summary_retry",
              modifier = Modifier.weight(1f),
            )
            SecondaryButton(
              text = stringResource(R.string.summary_discard),
              onClick = onBack,
              tag = "summary_discard",
            )
          }
          if (state.showOpenSetup) {
            TextButton(
              onClick = onOpenSetup,
              modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("summary_open_setup"),
            ) {
              Text(text = stringResource(R.string.ai_setup_gate_setup))
            }
          }
        }

        TransformPromptPhase.SAVED -> {
          val noteId = state.savedNoteId
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PrimaryButton(
              text = stringResource(R.string.summary_open_note),
              onClick = { if (noteId != null) onOpenNote(noteId) },
              tag = "summary_open_note",
              enabled = noteId != null,
              modifier = Modifier.weight(1f),
            )
            SecondaryButton(
              text = stringResource(R.string.summary_done),
              onClick = onDone,
              tag = "summary_done",
            )
          }
        }

        TransformPromptPhase.UNSUPPORTED_PRESET,
        TransformPromptPhase.EMPTY_SOURCES ->
          SecondaryButton(
            text = stringResource(R.string.action_back),
            onClick = onBack,
            tag = "summary_back",
            modifier = Modifier.fillMaxWidth(),
          )
      }
    }
  }
}

@Composable
private fun PrimaryButton(
  text: String,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
  enabled: Boolean = true,
) {
  Button(
    onClick = onClick,
    enabled = enabled,
    modifier = modifier.heightIn(min = 48.dp).testTag(tag),
    shape = CircleShape,
    colors =
      ButtonDefaults.buttonColors(
        containerColor = MaterialTheme.colorScheme.tertiary,
        contentColor = MaterialTheme.colorScheme.onTertiary,
        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
      ),
  ) {
    Text(text = text)
  }
}

@Composable
private fun SecondaryButton(
  text: String,
  onClick: () -> Unit,
  tag: String,
  modifier: Modifier = Modifier,
) {
  TextButton(
    onClick = onClick,
    modifier = modifier.heightIn(min = 48.dp).testTag(tag),
  ) {
    Text(text = text)
  }
}
