package com.thoughts.app.ui.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.ai.AiSetupViewModel

/**
 * Stateful wrapper for the setup screen. The ViewModel `StateFlow` is collected exactly once here;
 * the screen receives plain values and callbacks.
 */
@Composable
fun AiSetupRoute(
  viewModel: AiSetupViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  AiSetupScreen(
    state = state,
    onBack = onBack,
    onLicenseCheckedChange = viewModel::setLicenseChecked,
    onDownload = viewModel::downloadAll,
    onCancelDownload = viewModel::cancelDownload,
    onRetry = viewModel::retryDownload,
    onNotNow = onBack,
    modifier = modifier,
  )
}
