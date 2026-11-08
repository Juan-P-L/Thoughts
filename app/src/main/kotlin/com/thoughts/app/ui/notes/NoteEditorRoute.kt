package com.thoughts.app.ui.notes

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thoughts.app.feature.notes.NoteEditorViewModel
import com.thoughts.app.ui.notes.markdown.MarkdownEditing

/**
 * Stateful wrapper for the editor. Both the top-bar back arrow and system back flush a pending
 * debounce before the entry pops; ON_STOP flushes too, so leaving the app cannot drop an edit.
 */
@Composable
fun NoteEditorRoute(
  viewModel: NoteEditorViewModel,
  onBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val state by viewModel.uiState.collectAsStateWithLifecycle()

  BackHandler { viewModel.flushThen(onBack) }

  val lifecycleOwner = LocalLifecycleOwner.current
  DisposableEffect(lifecycleOwner) {
    val observer =
      LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_STOP) {
          viewModel.flush()
        }
      }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  NoteEditorScreen(
    state = state,
    onBack = { viewModel.flushThen(onBack) },
    onTitleChange = viewModel::onTitleChange,
    onBodyChange = viewModel::onBodyChange,
    onTagInputChange = viewModel::onTagInputChange,
    onSubmitTag = viewModel::submitTag,
    onRemoveTag = viewModel::removeTag,
    onTogglePreview = viewModel::setPreview,
    onFormat = { format -> viewModel.onBodyChange(MarkdownEditing.apply(state.body, format)) },
    modifier = modifier,
  )
}
