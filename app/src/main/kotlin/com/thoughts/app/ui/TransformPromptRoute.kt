package com.thoughts.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.feature.transform.TransformPromptViewModel
import com.thoughts.app.ui.transform.TransformPromptScreen

/**
 * Collects the prompt `StateFlow` once and forwards intents to the ViewModel.
 *
 * Retry uses the app language the shell resolved for this composition, so a stopped or failed
 * summary re-runs in the current UI language. The initial generation keeps the factory snapshot.
 * Back cancels an in-flight stream before popping, so leaving the screen never keeps a generation
 * running and never persists a partial result. `Done` and `Discard` are the same pop.
 */
@Composable
fun TransformPromptRoute(
  viewModel: TransformPromptViewModel,
  language: AppLanguage,
  onBack: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onOpenAiSetup: () -> Unit,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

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
    onRetry = { viewModel.retry(language.code) },
    onDone = leave,
    onOpenSetup = onOpenAiSetup,
    onOpenNote = onOpenNote,
    onBack = leave,
  )
}
