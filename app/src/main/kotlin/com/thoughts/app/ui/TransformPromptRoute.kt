package com.thoughts.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.transform.TransformPromptViewModel
import com.thoughts.app.ui.transform.TransformPromptScreen

/**
 * Collects the prompt `StateFlow` once and forwards intents to the ViewModel.
 *
 * Back cancels an in-flight stream before popping, so leaving the screen never keeps a generation
 * running and never persists a partial result. `Done` and `Discard` are the same pop.
 */
@Composable
fun TransformPromptRoute(
  viewModel: TransformPromptViewModel,
  onBack: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onOpenAiSetup: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val language = LocalConfiguration.current.locales[0].language

  val leave: () -> Unit = {
    viewModel.onBack()
    onBack()
  }

  BackHandler(onBack = leave)

  TransformPromptScreen(
    state = state,
    onDraftChange = viewModel::onDraftChange,
    onStop = viewModel::stop,
    onSave = viewModel::save,
    onRetry = { viewModel.retry(language) },
    onDone = leave,
    onOpenSetup = onOpenAiSetup,
    onOpenNote = onOpenNote,
    onBack = leave,
  )
}
