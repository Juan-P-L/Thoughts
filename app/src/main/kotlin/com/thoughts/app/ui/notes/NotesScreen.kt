package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R
import com.thoughts.app.feature.notes.NotesUiState

/**
 * Start destination. Stateless: the stateful [com.thoughts.app.ui.notes.NotesRoute] feeds it the
 * observed note list, the search query, the tag filters and delete/undo callbacks.
 *
 * The search field sits below the large top app bar and above the tag row; the raw query stays in
 * the field, while [NotesUiState.hasSearchTerms] decides whether the no-results state uses
 * search-specific copy and the `Clear search` action (punctuation-only input does not count).
 *
 * Empty-state precedence: loading -> spinner; no active notes -> the no-notes state; active notes but
 * no matches -> the filtered-empty state with search/tag clear actions; otherwise the list. The
 * filter row stays visible in the filtered-empty state so the selection can be changed, and the FAB
 * stays available.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
  state: NotesUiState,
  onOpenSettings: () -> Unit,
  onCreateNote: () -> Unit,
  onOpenNote: (Long) -> Unit,
  onDeleteNote: (Long) -> Unit,
  onToggleTagFilter: (Long) -> Unit,
  onClearTagFilters: () -> Unit,
  onSearchQueryChange: (String) -> Unit = {},
  onUndoDelete: () -> Unit,
  onPendingDeleteDismissed: () -> Unit,
  modifier: Modifier = Modifier,
  nowMillis: Long = System.currentTimeMillis(),
) {
  val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
  val snackbarHostState = remember { SnackbarHostState() }
  val deletedMessage = stringResource(R.string.note_deleted)
  val undoLabel = stringResource(R.string.note_undo)
  val searchFieldLabel = stringResource(R.string.notes_search_hint)
  val focusManager = LocalFocusManager.current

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
    // The Scaffold insets are applied once here (including the top app bar's status-bar inset) and
    // consumed so the LazyColumn only needs its own horizontal/bottom content padding.
    Column(
      modifier =
        Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    ) {
      TextField(
        value = state.searchQuery,
        onValueChange = onSearchQueryChange,
        modifier =
          Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("notes_search_field")
            .semantics { contentDescription = searchFieldLabel },
        placeholder = { Text(text = stringResource(R.string.notes_search_hint)) },
        leadingIcon = {
          Icon(
            painter = painterResource(R.drawable.ic_search),
            contentDescription = null,
          )
        },
        trailingIcon =
          if (state.searchQuery.isNotEmpty()) {
            {
              IconButton(
                onClick = { onSearchQueryChange("") },
                modifier = Modifier.testTag("notes_search_clear"),
              ) {
                Icon(
                  painter = painterResource(R.drawable.ic_close),
                  contentDescription = stringResource(R.string.notes_search_clear),
                )
              }
            }
          } else {
            null
          },
        singleLine = true,
        shape = RoundedCornerShape(percent = 50),
        // DESIGN.md assigns input containers to Surface Container; the Material default filled field
        // uses the off-palette surfaceVariant role. Transparent indicators keep the pure filled pill.
        colors =
          TextFieldDefaults.colors(
            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
            focusedTextColor = MaterialTheme.colorScheme.onSurface,
            unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
            focusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedPlaceholderColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedLeadingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            focusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            unfocusedTrailingIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
            cursorColor = MaterialTheme.colorScheme.primary,
          ),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
      )
      if (state.filterTags.isNotEmpty()) {
        TagFilterRow(
          tags = state.filterTags,
          selectedTagIds = state.selectedTagIds,
          onToggleTag = onToggleTagFilter,
        )
      }

      when {
        state.isLoading -> {
          Column(
            modifier = Modifier.weight(1f).fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
          ) {
            CircularProgressIndicator()
          }
        }

        state.notes.isEmpty() -> {
          EmptyNotesContent(modifier = Modifier.weight(1f).fillMaxSize())
        }

        state.visibleNotes.isEmpty() -> {
          NoMatchesContent(
            query = state.searchQuery,
            hasSearchTerms = state.hasSearchTerms,
            hasSelectedTags = state.selectedTagIds.isNotEmpty(),
            onClearSearch = { onSearchQueryChange("") },
            onClearFilters = onClearTagFilters,
            modifier = Modifier.weight(1f).fillMaxSize(),
          )
        }

        else -> {
          LazyColumn(
            modifier =
              Modifier.weight(1f)
                .fillMaxSize()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding =
              PaddingValues(
                start = 16.dp,
                top = 16.dp,
                end = 16.dp,
                bottom = 96.dp,
              ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            items(
              items = state.visibleNotes,
              key = { item -> item.note.id },
              contentType = { "note_card" },
            ) { item ->
              NoteCard(
                item = item,
                nowMillis = nowMillis,
                onOpen = { onOpenNote(item.note.id) },
                onDelete = { onDeleteNote(item.note.id) },
              )
            }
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
      modifier = Modifier.testTag("notes_empty_title"),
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

@Composable
private fun NoMatchesContent(
  query: String,
  hasSearchTerms: Boolean,
  hasSelectedTags: Boolean,
  onClearSearch: () -> Unit,
  onClearFilters: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Column(
    modifier = modifier.padding(start = 24.dp, top = 48.dp, end = 24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    Text(
      text =
        if (hasSearchTerms) {
          stringResource(R.string.notes_search_no_matches_title)
        } else {
          stringResource(R.string.notes_no_matches_title)
        },
      style = MaterialTheme.typography.headlineMedium,
      color = MaterialTheme.colorScheme.onSurface,
      modifier = Modifier.testTag("notes_no_matches_title"),
    )
    Text(
      text =
        if (hasSearchTerms) {
          stringResource(
            if (hasSelectedTags) {
              R.string.notes_search_no_matches_filtered_body
            } else {
              R.string.notes_search_no_matches_body
            },
            query,
          )
        } else {
          stringResource(R.string.notes_no_matches_body)
        },
      style = MaterialTheme.typography.bodyLarge,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (hasSearchTerms) {
      TextButton(onClick = onClearSearch, modifier = Modifier.testTag("notes_clear_search")) {
        Text(text = stringResource(R.string.notes_search_clear))
      }
    }
    if (hasSelectedTags) {
      TextButton(onClick = onClearFilters, modifier = Modifier.testTag("notes_clear_filters")) {
        Text(text = stringResource(R.string.notes_clear_filters))
      }
    }
  }
}
