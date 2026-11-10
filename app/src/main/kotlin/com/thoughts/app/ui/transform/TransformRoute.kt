package com.thoughts.app.ui.transform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.feature.ai.AiSetupViewModel
import com.thoughts.app.feature.transform.TransformHandoff
import com.thoughts.app.feature.transform.TransformSelectionViewModel

/**
 * Stateful wrapper for the Transform picker.
 *
 * The selection ViewModel and the AI readiness ViewModel are separate: readiness is a distinct
 * parameter, so selection state stays untouched. Both `StateFlow`s are collected exactly once here;
 * rows receive plain values and callbacks. The handshake is prepared once the capability is ready and
 * is idempotent, so recomposition and revisits are safe.
 */
@Composable
fun TransformRoute(
  viewModel: TransformSelectionViewModel,
  aiSetupViewModel: AiSetupViewModel,
  onOpenPrompt: (TransformHandoff) -> Unit,
  onOpenAiSetup: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()
  val aiState by aiSetupViewModel.uiState.collectAsStateWithLifecycle()

  LaunchedEffect(aiState.readiness.transform.isReady) {
    if (aiState.readiness.transform.isReady) aiSetupViewModel.prepare(AiCapability.TRANSFORM)
  }

  TransformScreen(
    state = state,
    gate = aiState.transformGate,
    onToggleNote = viewModel::toggleNote,
    onSelectAll = viewModel::selectAll,
    onDeselectAll = viewModel::deselectAll,
    onSelectPreset = viewModel::selectPreset,
    // Guarded in handoff(): a deletion race cannot push an empty selection.
    onTransform = { viewModel.handoff()?.let(onOpenPrompt) },
    onOpenAiSetup = onOpenAiSetup,
    onRetryEngine = { aiSetupViewModel.prepare(AiCapability.TRANSFORM) },
    modifier = modifier,
  )
}
