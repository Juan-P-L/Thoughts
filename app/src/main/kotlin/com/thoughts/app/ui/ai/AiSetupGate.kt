package com.thoughts.app.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.feature.ai.AiGateState

/**
 * Shared AI gate card. It is visible while the capability is not ready, while the engine handshake
 * is still cold/warming, and after an engine failure; it disappears at `Warm`.
 */
@Composable
fun AiSetupGate(
  gate: AiGateState,
  onOpenSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  modifier: Modifier = Modifier,
) {
  if (!gate.isVisible) return

  val tag =
    when (gate.capability) {
      AiCapability.TRANSFORM -> "ai_gate_transform"
      AiCapability.ASK -> "ai_gate_ask"
    }
  val accent =
    if (gate.failure != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary

  Surface(
    modifier = modifier.fillMaxWidth().testTag(tag),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Icon(
          painter = painterResource(R.drawable.ic_transform),
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text = stringResource(capabilityLabel(gate.capability)),
          style = MaterialTheme.typography.titleSmall,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }

      if (!gate.capabilityReadiness.isReady) {
        Text(
          text = stringResource(blockedReason(gate.capability)),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (gate.isWarming) {
        Text(
          text = stringResource(R.string.ai_setup_state_warming),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.tertiary,
          modifier = Modifier.testTag("ai_gate_warming"),
        )
      }
      if (gate.failure != null) {
        Text(
          text = stringResource(R.string.ai_setup_gate_engine_error),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.testTag("ai_gate_engine_error"),
        )
        TextButton(
          onClick = onRetryEngine,
          modifier = Modifier.testTag("ai_gate_retry"),
        ) {
          Text(text = stringResource(R.string.ai_setup_retry))
        }
      }
      if (!gate.capabilityReadiness.isReady || gate.failure != null) {
        TextButton(
          onClick = onOpenSetup,
          modifier = Modifier.testTag("ai_gate_setup"),
        ) {
          Text(text = stringResource(R.string.ai_setup_gate_setup))
        }
      }
    }
  }
}

private fun capabilityLabel(capability: AiCapability): Int =
  when (capability) {
    AiCapability.TRANSFORM -> R.string.ai_setup_capability_transform
    AiCapability.ASK -> R.string.ai_setup_capability_ask
  }

private fun blockedReason(capability: AiCapability): Int =
  when (capability) {
    AiCapability.TRANSFORM -> R.string.ai_setup_gate_transform_blocked
    AiCapability.ASK -> R.string.ai_setup_gate_ask_blocked
  }
