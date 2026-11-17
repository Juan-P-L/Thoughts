package com.thoughts.app.ui.askai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.feature.askai.AskAiViewModel

@Composable
fun AskAiRoute(
  viewModel: AskAiViewModel,
  state: AiSetupUiState,
  onOpenSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  onOpenSource: (Long) -> Unit = {},
) {
  val session by viewModel.uiState.collectAsStateWithLifecycle()
  val language = LocalConfiguration.current.locales[0].language
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  AskAiScreen(
    state = state,
    session = session,
    onOpenSetup = onOpenSetup,
    onRetryEngine = onRetryEngine,
    onQuestionChange = viewModel::editQuestion,
    onSubmit = {
      viewModel.submit(language, state.askGate.actionEnabled)
      focus.clearFocus()
      keyboard?.hide()
    },
    onStop = viewModel::stop,
    onClear = viewModel::clearSession,
    onToggleSources = viewModel::toggleSources,
    onOpenSource = { viewModel.openSource(it, onOpenSource) },
  )
}
