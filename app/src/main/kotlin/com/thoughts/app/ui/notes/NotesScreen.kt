package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.notes.NotesUiState
import com.thoughts.app.ui.notes.NoteCard

/**
 * Start destination. Stateless: the stateful [com.thoughts.app.ui.notes.NotesRoute] feeds it the
 * observed note list and delete/undo callbacks.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
  state: NotesUiState,
  onOpenSettings: () -> Unit,
  onCreateNote: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onDeleteNote: (Long) -> Unit,
  onUndoDelete: () -> Unit,
  onPendingDeleteDismissed: () -> Unit,
  modifier: Modifier = Modifier,
  nowMillis: Long = System.currentTimeMillis(),
) {
  val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
  val snackbarHostState = remember { SnackbarHostState() }
  val deletedMessage = stringResource(R.string.note_deleted)
  val undoLabel = stringResource(R.string.note_undo)

  LaunchedEffect(state.pendingDelete?.noteId) {
    val pending = state.pendingDelete
    if (pending == null) {
      snackbarHostState.currentSnackbarData?.dismiss()
      return@LaunchedEffect
    }
    val result =
      snackbarHostState.showSnackbar(
        message = deletedMessage,
        actionLabel = undoLabel,
        duration = androidx.compose.material3.SnackbarDuration.Indefinite,
      )
    when (result) {
      SnackbarResult.ActionPerformed -> onUndoDelete()
      SnackbarResult.Dismissed -> onPendingDeleteDismissed()
    }
  }

  Scaffold(
    modifier = modifier.fillMaxSize().testTag("notes_screen"),
    topBar = {
      LargeTopAppBar(
        title = { Text(text = stringResource(R.string.notes_title)) },
        actions = {
          IconButton(onClick = onOpenSettings) {
            Icon(
              painter = painterResource(R.drawable.ic_settings),
              contentDescription = stringResource(R.string.notes_open_settings),
            )
          }
        },
        scrollBehavior = scrollBehavior,
      )
    },
    floatingActionButton = {
      ExtendedFloatingActionButton(
        onClick = onCreateNote,
        modifier = Modifier.testTag("notes_new_note"),
        icon = {
          Icon(
            painter = painterResource(R.drawable.ic_add),
            contentDescription = null,
          )
        },
        text = { Text(text = stringResource(R.string.notes_new_note)) },
      )
    },
    snackbarHost = { SnackbarHost(snackbarHostState) },
  ) { innerPadding ->
    when {
      state.isLoading -> {
        Column(
          modifier = Modifier.fillMaxSize().padding(innerPadding),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.Center,
        ) {
          CircularProgressIndicator()
        }
      }

      state.notes.isEmpty() -> {
        EmptyNotesContent(modifier = Modifier.fillMaxSize().padding(innerPadding))
      }

      else -> {
        LazyColumn(
          modifier =
            Modifier.fillMaxSize()
              .nestedScroll(scrollBehavior.nestedScrollConnection)
              .consumeWindowInsets(innerPadding),
          contentPadding =
            PaddingValues(
              start = 16.dp,
              top = innerPadding.calculateTopPadding() + 16.dp,
              end = 16.dp,
              bottom = innerPadding.calculateBottomPadding() + 96.dp,
            ),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          items(items = state.notes, key = { it.id }) { note ->
            NoteCard(
              note = note,
              nowMillis = nowMillis,
              onOpen = { onOpenNote(note.id) },
              onDelete = { onDeleteNote(note.id) },
            )
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyNotesContent(modifier: Modifier = Modifier) {
  Column(
    modifier = modifier.padding(start = 24.dp, top = 48.dp, end = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text = stringResource(R.string.notes_empty_title),
      style = MaterialTheme.typography.headlineMedium,
      color = MaterialTheme.colorScheme.onSurface,
    )
    Text(
      text = stringResource(R.string.notes_empty_body),
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = stringResource(R.string.notes_empty_example),
      style = MaterialTheme.typography.bodyMedium,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
