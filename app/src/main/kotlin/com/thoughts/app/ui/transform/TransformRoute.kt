package com.thoughts.app.ui.transform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.transform.TransformHandoff
import com.thoughts.app.feature.transform.TransformSelectionViewModel

/**
 * Stateful wrapper for the Transform picker. The ViewModel `StateFlow` is collected exactly once
 * here; rows receive plain values and callbacks, so no per-row flow collection happens.
 */
@Composable
fun TransformRoute(
  viewModel: TransformSelectionViewModel,
  onOpenPrompt: (TransformHandoff) -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  TransformScreen(
    state = state,
    onToggleNote = viewModel::toggleNote,
    onSelectAll = viewModel::selectAll,
    onDeselectAll = viewModel::deselectAll,
    onSelectPreset = viewModel::selectPreset,
    // Guarded in handoff(): a deletion race cannot push an empty selection.
    onTransform = { viewModel.handoff()?.let(onOpenPrompt) },
    modifier = modifier,
  )
}
