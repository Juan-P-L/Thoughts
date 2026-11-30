package com.thoughts.app.ui.askai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.feature.ai.AiSetupUiState
import com.thoughts.app.feature.askai.AskAiViewModel

/**
 * Submits with the app language the shell resolved, not the device locale. The ViewModel freezes
 * that value per execution, so switching the preference later never rewrites a running answer.
 */
@Composable
fun AskAiRoute(
  viewModel: AskAiViewModel,
  state: AiSetupUiState,
  language: AppLanguage,
  onOpenSetup: () -> Unit,
  onRetryEngine: () -> Unit,
  onOpenSource: (Long) -> Unit = {},
) {
  val session by viewModel.uiState.collectAsStateWithLifecycle()
  val focus = LocalFocusManager.current
  val keyboard = LocalSoftwareKeyboardController.current
  AskAiScreen(
    state = state,
    session = session,
    onOpenSetup = onOpenSetup,
    onRetryEngine = onRetryEngine,
    onQuestionChange = viewModel::editQuestion,
    onSubmit = {
      viewModel.submit(language.code, state.askGate.actionEnabled)
      focus.clearFocus()
      keyboard?.hide()
    },
    onStop = viewModel::stop,
    onClear = viewModel::clearSession,
    onToggleSources = viewModel::toggleSources,
    onOpenSource = { viewModel.openSource(it, onOpenSource) },
  )
}
