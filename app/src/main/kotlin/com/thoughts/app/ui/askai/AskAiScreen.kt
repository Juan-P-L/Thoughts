package com.thoughts.app.ui.askai

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.ai.AskFailure
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.feature.askai.AskAiUiState
import com.thoughts.app.feature.askai.AskPhase
import com.thoughts.app.ui.ai.AiSetupGate

/** One temporary exchange. Source disclosure and saving belong to the subsequent answer features. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskAiScreen(
  state: AiSetupUiState,
  onOpenSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  modifier: Modifier = Modifier,
  session: AskAiUiState = AskAiUiState(),
  onQuestionChange: (String) -> Unit = {},
  onSubmit: () -> Unit = {},
  onStop: () -> Unit = {},
  onClear: () -> Unit = {},
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("ask_ai_screen"),
    contentWindowInsets = WindowInsets(0.dp),
    topBar = {
      TopAppBar(title = { Text(stringResource(R.string.ask_ai_title)) }, actions = {
        TextButton(onClick = onClear, modifier = Modifier.testTag("ask_clear")) {
          Text(stringResource(R.string.ask_ai_clear))
        }
      })
    },
  ) { innerPadding ->
    Column(Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding).imePadding()) {
      Column(
        modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Text(stringResource(R.string.ask_ai_scope), style = MaterialTheme.typography.labelLarge)
        Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerHigh,
          contentColor = MaterialTheme.colorScheme.tertiary) {
          Text(stringResource(R.string.ask_ai_on_device), modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelLarge)
        }
        AiSetupGate(gate = state.askGate, onOpenSetup = onOpenSetup, onRetryEngine = onRetryEngine)
        if (session.question.isEmpty()) {
          Text(stringResource(R.string.ask_ai_headline), style = MaterialTheme.typography.headlineMedium)
          Text(stringResource(R.string.ask_ai_body), style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
          Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Message(session.question, true, "ask_question")
          }
          if (session.answer.isNotEmpty()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
              Message(session.answer, false, "ask_answer")
            }
          }
        }
        val feedback = when (session.phase) {
          AskPhase.ANSWERED -> R.string.ask_ai_completed
          AskPhase.CANCELLED -> R.string.ask_ai_stopped
          AskPhase.FAILED -> if (session.failure == AskFailure.UNAVAILABLE) R.string.ask_ai_unavailable else R.string.ask_ai_failed
          else -> null
        }
        feedback?.let {
          Text(stringResource(it), modifier = Modifier.testTag("ask_feedback").semantics { liveRegion = LiveRegionMode.Polite },
            color = if (session.phase == AskPhase.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
      if (session.isRunning) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp)) {
          CircularProgressIndicator(Modifier.size(24.dp).testTag("ask_progress"))
          Text(stringResource(if (session.phase == AskPhase.RETRIEVING) R.string.ask_ai_retrieving else R.string.ask_ai_generating),
            modifier = Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
          TextButton(onClick = onStop, modifier = Modifier.heightIn(min = 48.dp).testTag("ask_stop")) {
            Text(stringResource(R.string.summary_stop))
          }
        }
      }
      Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(value = session.composer, onValueChange = onQuestionChange,
          modifier = Modifier.weight(1f).testTag("ask_input"), maxLines = 3,
          enabled = !session.isRunning, label = { Text(stringResource(R.string.ask_ai_question_label)) })
        FilledTonalButton(onClick = onSubmit,
          enabled = state.askGate.actionEnabled && !session.isRunning && session.composer.isNotBlank(),
          modifier = Modifier.heightIn(min = 48.dp).testTag("ask_send"),
          colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer,
            contentColor = MaterialTheme.colorScheme.onTertiaryContainer)) {
          Text(stringResource(R.string.ask_ai_send))
        }
      }
    }
  }
}

@Composable
private fun Message(text: String, question: Boolean, tag: String) {
  Surface(modifier = Modifier.widthIn(max = 360.dp).testTag(tag).semantics(mergeDescendants = true) { }, shape = RoundedCornerShape(24.dp),
    color = if (question) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
    contentColor = if (question) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface) {
    Text(text, modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
  }
}
