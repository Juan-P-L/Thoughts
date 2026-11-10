package com.thoughts.app.ui.ai

import androidx.annotation.StringRes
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiReadiness
import com.thoughts.app.domain.setup.AiReadinessBlocker
import com.thoughts.app.domain.setup.AiReadinessSnapshot
import com.thoughts.app.domain.setup.CapabilityReadiness
import com.thoughts.app.feature.ai.AiSetupUiState

@StringRes
fun AiReadiness.titleRes(): Int =
  when (this) {
    AiReadiness.NOTES_ONLY -> R.string.ai_setup_state_notes_only
    AiReadiness.DEGRADED -> R.string.ai_setup_state_degraded
    AiReadiness.READY -> R.string.ai_setup_state_ready
  }

@StringRes
fun AiReadiness.bodyRes(): Int =
  when (this) {
    AiReadiness.NOTES_ONLY -> R.string.ai_setup_state_notes_only_body
    AiReadiness.DEGRADED -> R.string.ai_setup_state_degraded_body
    AiReadiness.READY -> R.string.ai_setup_state_ready_body
  }

/**
 * Localized blocker text. A corrupt or failed pack is "needs a re-download" rather than a plain
 * missing-pack message, so the repair path matches the persisted row.
 */
@StringRes
fun blockerRes(blocker: AiReadinessBlocker, snapshot: AiReadinessSnapshot): Int =
  when (blocker) {
    AiReadinessBlocker.LANGUAGE_PACK ->
      if (packFailed(snapshot.llmPack?.state)) {
        R.string.ai_setup_blocker_redownload
      } else {
        R.string.ai_setup_blocker_language
      }
    AiReadinessBlocker.EMBEDDING_PACK ->
      if (packFailed(snapshot.embeddingPack?.state)) {
        R.string.ai_setup_blocker_redownload
      } else {
        R.string.ai_setup_blocker_embedding
      }
    AiReadinessBlocker.INDEX -> R.string.ai_setup_blocker_index
  }

private fun packFailed(state: ModelPackState?): Boolean =
  state == ModelPackState.CORRUPT || state == ModelPackState.FAILED

/** Capability label used by the setup rows and Settings. */
@StringRes
fun AiCapability.labelRes(): Int =
  when (this) {
    AiCapability.TRANSFORM -> R.string.ai_setup_capability_transform
    AiCapability.ASK -> R.string.ai_setup_capability_ask
  }

/**
 * Readiness card: state title plus body, icon plus text (never color-only). Warming and engine
 * failures take precedence so the transient handshake is visible before the first AI action.
 */
@Composable
fun AiReadinessCard(state: AiSetupUiState, modifier: Modifier = Modifier) {
  val engineFailed = state.engineFailed
  val titleRes =
    when {
      state.isEngineWarming -> R.string.ai_setup_state_warming
      engineFailed -> R.string.ai_setup_state_engine_failed
      else -> state.readiness.readiness.titleRes()
    }
  val accent =
    if (engineFailed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.tertiary

  Surface(
    modifier = modifier.fillMaxWidth().testTag("ai_setup_state"),
    shape = RoundedCornerShape(24.dp),
    color = MaterialTheme.colorScheme.surfaceContainer,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Icon(
        painter = painterResource(R.drawable.ic_transform),
        contentDescription = null,
        tint = accent,
        modifier = Modifier.size(24.dp),
      )
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = stringResource(titleRes),
          style = MaterialTheme.typography.titleMedium,
          color = accent,
        )
        Text(
          text = stringResource(state.readiness.readiness.bodyRes()),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

/** One capability row with an explicit text state. */
@Composable
fun AiCapabilityRow(
  readiness: CapabilityReadiness,
  snapshot: AiReadinessSnapshot,
  modifier: Modifier = Modifier,
) {
  val stateText =
    if (readiness.isReady) {
      stringResource(R.string.ai_setup_capability_ready)
    } else {
      val labels = mutableListOf<String>()
      readiness.blockers.forEach { blocker ->
        labels += stringResource(blockerRes(blocker, snapshot))
      }
      labels.joinToString(separator = " · ")
    }
  val tag =
    when (readiness.capability) {
      AiCapability.TRANSFORM -> "ai_setup_capability_transform"
      AiCapability.ASK -> "ai_setup_capability_ask"
    }
  Row(
    modifier = modifier.fillMaxWidth().testTag(tag),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = stringResource(readiness.capability.labelRes()),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = stateText,
      style = MaterialTheme.typography.bodyMedium,
      color =
        if (readiness.isReady) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.onSurfaceVariant
        },
    )
  }
}
