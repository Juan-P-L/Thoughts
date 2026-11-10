package com.thoughts.app.ui.askai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.ui.ai.AiSetupGate

/**
 * Stateless top-level placeholder for the grounded Ask AI conversation.
 *
 * Ask still has no question input in this slice. Its surface is gated on capability readiness: the
 * gate card appears whenever Ask is not ready or the process-wide engine handshake is not `Warm`.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AskAiScreen(
  state: AiSetupUiState,
  onOpenSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("ask_ai_screen"),
    topBar = { TopAppBar(title = { Text(text = stringResource(R.string.ask_ai_title)) }) },
  ) { innerPadding ->
    Column(
      modifier =
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      AiSetupGate(
        gate = state.askGate,
        onOpenSetup = onOpenSetup,
        onRetryEngine = onRetryEngine,
      )
      Text(
        text = stringResource(R.string.ask_ai_headline),
        style = MaterialTheme.typography.headlineMedium,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = stringResource(R.string.ask_ai_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Row(verticalAlignment = Alignment.CenterVertically) {
        // DESIGN.md "AI badge": surface-container-high pill with tertiary (sky-cyan) content. This
        // keeps AI affordances on the documented accent instead of Material's baseline pink.
        Surface(
          shape = CircleShape,
          color = MaterialTheme.colorScheme.surfaceContainerHigh,
          contentColor = MaterialTheme.colorScheme.tertiary,
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              painter = painterResource(R.drawable.ic_transform),
              contentDescription = null,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = stringResource(R.string.ask_ai_on_device),
              style = MaterialTheme.typography.labelMedium,
            )
          }
        }
      }
    }
  }
}
