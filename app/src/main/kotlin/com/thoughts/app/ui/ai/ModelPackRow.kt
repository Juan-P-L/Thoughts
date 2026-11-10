package com.thoughts.app.ui.ai

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.feature.ai.ModelPackRowStatus
import com.thoughts.app.feature.ai.ModelPackRowUiState

/** Formats a byte count with the platform's short file-size units. */
@Composable
fun rememberFormattedSize(bytes: Long): String {
  val context = LocalContext.current
  return remember(context, bytes) { Formatter.formatShortFileSize(context, bytes) }
}

/**
 * One model pack row: name, version, size, state and, while its role is active, progress. State is
 * always text; the progress bar adds a percent state description for accessibility.
 */
@Composable
fun ModelPackRow(row: ModelPackRowUiState, modifier: Modifier = Modifier) {
  val nameRes =
    when (row.role) {
      ModelPackRole.LLM -> R.string.ai_setup_model_language
      ModelPackRole.EMBEDDING -> R.string.ai_setup_model_embedding
    }
  val tag =
    when (row.role) {
      ModelPackRole.LLM -> "ai_setup_model_llm"
      ModelPackRole.EMBEDDING -> "ai_setup_model_embedding"
    }
  val formattedSize = rememberFormattedSize(row.sizeBytes)
  val downloaded = rememberFormattedSize(row.bytesDownloaded)

  Surface(
    modifier = modifier.fillMaxWidth().testTag(tag),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Text(
        text = stringResource(nameRes),
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Text(
        text = "${row.version} · $formattedSize",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      when (row.status) {
        ModelPackRowStatus.DOWNLOADING -> {
          Text(
            text = stringResource(R.string.ai_setup_model_downloading, downloaded, formattedSize),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
          )
          row.progressFraction?.let { fraction ->
            val percent = row.percent ?: 0
            LinearProgressIndicator(
              progress = { fraction },
              modifier =
                Modifier.fillMaxWidth().testTag("ai_setup_progress").semantics {
                  stateDescription = "$percent%"
                },
            )
          }
        }
        ModelPackRowStatus.RETRYING ->
          Text(
            text = stringResource(R.string.ai_setup_model_retrying),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
          )
        ModelPackRowStatus.VERIFYING ->
          Text(
            text = stringResource(R.string.ai_setup_model_verifying),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.tertiary,
          )
        ModelPackRowStatus.NOT_DOWNLOADED ->
          Text(
            text = stringResource(R.string.ai_setup_model_not_downloaded),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        ModelPackRowStatus.WAITING ->
          Text(
            text = stringResource(R.string.ai_setup_model_waiting),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        ModelPackRowStatus.INSTALLED ->
          Text(
            text = stringResource(R.string.ai_setup_model_installed, formattedSize),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
          )
        ModelPackRowStatus.FAILED ->
          Text(
            text = stringResource(R.string.ai_setup_model_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
          )
        ModelPackRowStatus.NEEDS_REDOWNLOAD ->
          Text(
            text = stringResource(R.string.ai_setup_model_corrupt),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.error,
          )
      }
    }
  }
}
