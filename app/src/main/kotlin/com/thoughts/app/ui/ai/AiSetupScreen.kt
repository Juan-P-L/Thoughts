package com.thoughts.app.ui.ai

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.ai.AiSetupError
import com.thoughts.app.feature.ai.AiSetupUiState

/**
 * Dedicated AI setup surface.
 *
 * The destination `Scaffold` keeps `contentWindowInsets = WindowInsets(0.dp)` because the shell root
 * owns the navigation-bar inset; the setup column scrolls inside that single inset at 320 dp and
 * 1.3x. Readiness, both packs, progress, the license notice/link, and the errors are all text-first;
 * color is never the only signal.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiSetupScreen(
  state: AiSetupUiState,
  onBack: () -> Unit,
  onLicenseCheckedChange: (Boolean) -> Unit,
  onDownload: () -> Unit,
  onCancelDownload: () -> Unit,
  onRetry: () -> Unit,
  onNotNow: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Scaffold(
    modifier = modifier.fillMaxSize().testTag("ai_setup_screen"),
    contentWindowInsets = WindowInsets(0.dp),
    topBar = {
      TopAppBar(
        title = { Text(text = stringResource(R.string.ai_setup_title)) },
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
        Modifier.fillMaxSize()
          .padding(innerPadding)
          .consumeWindowInsets(innerPadding)
          .verticalScroll(rememberScrollState())
          .padding(start = 16.dp, top = 8.dp, end = 16.dp, bottom = 16.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      AiReadinessCard(state = state)

      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        key(state.readiness.transform.capability) {
          AiCapabilityRow(readiness = state.readiness.transform, snapshot = state.readiness)
        }
        key(state.readiness.ask.capability) {
          AiCapabilityRow(readiness = state.readiness.ask, snapshot = state.readiness)
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = stringResource(R.string.ai_setup_section_models),
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
        if (!state.allPacksInstalled) {
          Text(
            text =
              stringResource(
                R.string.ai_setup_total_size,
                rememberFormattedSize(state.downloadSizeBytes),
              ),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("ai_setup_total_size"),
          )
          Text(
            text = stringResource(R.string.ai_setup_storage_hint),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        state.packs.forEach { row ->
          key(row.role) { ModelPackRow(row = row) }
        }
      }

      LicenseAcceptanceSection(
        accepted = state.licenseAccepted,
        checked = state.licenseChecked,
        onCheckedChange = onLicenseCheckedChange,
      )

      state.error?.let { error ->
        AiSetupErrorBanner(error = error, onRetry = onRetry)
      }

      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (state.sessionActive) {
          Button(
            onClick = onCancelDownload,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_setup_cancel"),
          ) {
            Text(text = stringResource(R.string.ai_setup_cancel))
          }
        } else if (!state.allPacksInstalled) {
          Button(
            onClick = onDownload,
            enabled = state.canDownload,
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("ai_setup_download"),
          ) {
            Text(text = stringResource(R.string.ai_setup_download))
          }
        }
        TextButton(
          onClick = onNotNow,
          modifier = Modifier.testTag("ai_setup_not_now"),
        ) {
          Text(text = stringResource(R.string.ai_setup_not_now))
        }
      }
    }
  }
}

@Composable
private fun AiSetupErrorBanner(error: AiSetupError, onRetry: () -> Unit) {
  Surface(
    modifier = Modifier.fillMaxWidth().testTag("ai_setup_error"),
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
          painter = painterResource(R.drawable.ic_close),
          contentDescription = null,
          tint = MaterialTheme.colorScheme.error,
          modifier = Modifier.size(20.dp),
        )
        Text(
          text =
            when (error) {
              is AiSetupError.Storage ->
                stringResource(
                  R.string.ai_setup_storage_blocked,
                  rememberFormattedSize(error.requiredBytes),
                  rememberFormattedSize(error.availableBytes),
                )
              AiSetupError.DownloadFailed -> stringResource(R.string.ai_setup_download_failed)
            },
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurface,
        )
      }
      Text(
        text = stringResource(R.string.ai_setup_notes_unchanged),
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      TextButton(onClick = onRetry, modifier = Modifier.testTag("ai_setup_retry")) {
        Text(text = stringResource(R.string.ai_setup_retry))
      }
    }
  }
}
