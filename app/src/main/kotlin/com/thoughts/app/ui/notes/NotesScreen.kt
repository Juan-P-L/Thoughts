package com.thoughts.app.ui.notes

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.thoughts.app.R

/**
 * Start destination. This slice only renders the static empty library state; note data and the note
 * list arrive with the notes features.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(
  onOpenSettings: () -> Unit,
  onCreateNote: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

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
  ) { innerPadding ->
    LazyColumn(
      modifier =
        Modifier.fillMaxSize()
          .nestedScroll(scrollBehavior.nestedScrollConnection)
          .consumeWindowInsets(innerPadding),
      contentPadding =
        PaddingValues(
          start = 16.dp,
          top = innerPadding.calculateTopPadding() + 24.dp,
          end = 16.dp,
          bottom = innerPadding.calculateBottomPadding() + 96.dp,
        ),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      item {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
    }
  }
}
