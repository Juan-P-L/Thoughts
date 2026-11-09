package com.thoughts.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.thoughts.app.feature.notes.NoteEditorViewModel
import com.thoughts.app.feature.notes.NotesEntryPoint
import com.thoughts.app.feature.notes.NotesViewModel
import com.thoughts.app.feature.transform.TransformSelectionViewModel
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.notes.NoteEditorRoute
import com.thoughts.app.ui.notes.NotesRoute
import com.thoughts.app.ui.settings.BackupSettingsRoute
import com.thoughts.app.ui.shell.AppBottomBar
import com.thoughts.app.ui.shell.TopLevelRoutes
import com.thoughts.app.ui.transform.TransformPromptScreen
import com.thoughts.app.ui.transform.TransformRoute
import dagger.hilt.android.EntryPointAccessors

/**
 * Application shell.
 *
 * A single root Scaffold owns the bottom bar and its navigation-bar inset. Every destination screen
 * owns its own Scaffold and top app bar, so the status bar inset is handled once by the top app bar
 * and the navigation-bar inset once by the bottom bar. The editor replaces the bottom bar while it
 * is the visible entry.
 */
@Composable
fun ThoughtsApp(modifier: Modifier = Modifier) {
  val navigationState = rememberAppNavigationState(startRoute = Notes, topLevelRoutes = TopLevelRoutes)
  val navigator = remember(navigationState) { AppNavigator(navigationState) }

  val context = LocalContext.current
  val repositories =
    remember(context) {
      val entryPoint =
        EntryPointAccessors.fromApplication(
          context.applicationContext,
          NotesEntryPoint::class.java,
        )
      NotesRepositories(
        notes = entryPoint.noteRepository(),
        tags = entryPoint.tagRepository(),
        noteTags = entryPoint.noteTagRepository(),
        reindexScheduler = entryPoint.reindexScheduler(),
      )
    }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0.dp),
    bottomBar = {
      if (navigationState.currentRoute !is NoteEditor) {
        AppBottomBar(selectedRoute = navigationState.topLevelRoute, onSelect = navigator::switchTo)
      }
    },
  ) { innerPadding ->
    NavDisplay(
      entries =
        navigationState.toDecoratedEntries(
          entryProvider {
            entry<Notes> {
              val viewModel: NotesViewModel =
                viewModel(
                  factory =
                    NotesViewModel.Factory(
                      repository = repositories.notes,
                      tagRepository = repositories.tags,
                      noteTagRepository = repositories.noteTags,
                    ),
                )
              NotesRoute(
                viewModel = viewModel,
                onOpenSettings = { navigator.push(Settings) },
                onOpenNote = { noteId -> navigator.push(NoteEditor(noteId)) },
              )
            }
            entry<Transform> {
              val viewModel: TransformSelectionViewModel =
                viewModel(
                  factory =
                    TransformSelectionViewModel.Factory(
                      noteRepository = repositories.notes,
                      tagRepository = repositories.tags,
                      noteTagRepository = repositories.noteTags,
                    ),
                )
              TransformRoute(
                viewModel = viewModel,
                onOpenPrompt = { handoff ->
                  navigator.push(
                    TransformPrompt(
                      sourceNoteIds = handoff.sourceNoteIds,
                      presetId = handoff.presetId,
                    ),
                  )
                },
              )
            }
            entry<AskAi> { AskAiScreen() }
            entry<Settings> { BackupSettingsRoute(onBack = navigator::goBack) }
            entry<NoteEditor> { key ->
              val viewModel: NoteEditorViewModel =
                viewModel(
                  factory =
                    NoteEditorViewModel.Factory(
                      noteId = key.noteId,
                      repository = repositories.notes,
                      tagRepository = repositories.tags,
                      noteTagRepository = repositories.noteTags,
                      reindexScheduler = repositories.reindexScheduler,
                    ),
                )
              NoteEditorRoute(viewModel = viewModel, onBack = navigator::goBack)
            }
            entry<TransformPrompt> { key ->
              TransformPromptScreen(
                sourceNoteIds = key.sourceNoteIds,
                presetId = key.presetId,
                onBack = navigator::goBack,
              )
            }
          }
        ),
      onBack = navigator::goBack,
      modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    )
  }
}

/** The three singleton repositories the Notes feature needs, resolved once per application. */
private data class NotesRepositories(
  val notes: com.thoughts.app.domain.repository.NoteRepository,
  val tags: com.thoughts.app.domain.repository.TagRepository,
  val noteTags: com.thoughts.app.domain.repository.NoteTagRepository,
  val reindexScheduler: com.thoughts.app.domain.index.ReindexScheduler,
)

/**
 * Navigation state for the shell.
 *
 * One [NavBackStack] is kept per top-level route so each destination retains its own history. The
 * selected top-level route is stored as an index because [NavKey] instances are not bundle-saveable
 * on their own. The Nav3 decorators keep saveable state and ViewModel stores alive per entry.
 */
class AppNavigationState(
  val startRoute: NavKey,
  val topLevelRoutes: List<NavKey>,
  private val selectedIndex: MutableIntState,
  val backStacks: Map<NavKey, NavBackStack<NavKey>>,
) {
  var topLevelRoute: NavKey
    get() = topLevelRoutes[selectedIndex.intValue]
    set(value) {
      val index = topLevelRoutes.indexOf(value)
      check(index >= 0) { "$value is not a top-level route" }
      selectedIndex.intValue = index
    }

  /** The last entry of the selected back stack; drives bottom-bar visibility. */
  val currentRoute: NavKey
    get() = backStacks.getValue(topLevelRoute).lastOrNull() ?: topLevelRoute

  /**
   * Converts the per-destination back stacks into decorated [NavEntry] instances. Only the start
   * route and the selected route are visible ("exit through home"). Hidden stacks keep their state
   * but are not composed.
   */
  @Composable
  fun toDecoratedEntries(entryProvider: (NavKey) -> NavEntry<NavKey>): List<NavEntry<NavKey>> {
    val decoratedEntries =
      topLevelRoutes.associateWith { route ->
        val decorators =
          listOf(
            rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
            rememberViewModelStoreNavEntryDecorator<NavKey>(),
          )
        rememberDecoratedNavEntries(
          backStack = backStacks.getValue(route),
          entryDecorators = decorators,
          entryProvider = entryProvider,
        )
      }

    val routesInUse =
      if (topLevelRoute == startRoute) {
        listOf(startRoute)
      } else {
        listOf(startRoute, topLevelRoute)
      }
    return routesInUse.flatMap { decoratedEntries[it].orEmpty() }
  }
}

/**
 * Creates the navigation state that survives tab switches, configuration changes and process death.
 */
@Composable
fun rememberAppNavigationState(
  startRoute: NavKey,
  topLevelRoutes: List<NavKey>,
): AppNavigationState {
  val topLevelRoutesSnapshot = remember(topLevelRoutes) { topLevelRoutes.toList() }
  val backStacks =
    topLevelRoutesSnapshot.associateWith { route -> rememberNavBackStack(route) }
  val selectedIndex =
    rememberSaveable {
      mutableIntStateOf(topLevelRoutesSnapshot.indexOf(startRoute).coerceAtLeast(0))
    }

  return remember(startRoute, topLevelRoutesSnapshot) {
    AppNavigationState(
      startRoute = startRoute,
      topLevelRoutes = topLevelRoutesSnapshot,
      selectedIndex = selectedIndex,
      backStacks = backStacks,
    )
  }
}

/**
 * Handles forward and back navigation. Back on a nested screen pops it; back on a non-home top-level
 * root returns to the start route; back on the start route does nothing so the system exits the app.
 */
class AppNavigator(private val state: AppNavigationState) {

  fun switchTo(route: NavKey) {
    require(route in state.topLevelRoutes) { "$route is not a top-level route" }
    state.topLevelRoute = route
  }

  fun push(route: NavKey) {
    require(route !in state.topLevelRoutes) { "$route is a top-level route; use switchTo" }
    state.backStacks.getValue(state.topLevelRoute).add(route)
  }

  fun goBack() {
    val currentStack = state.backStacks.getValue(state.topLevelRoute)
    val currentRoute = currentStack.last()
    if (currentRoute == state.topLevelRoute) {
      state.topLevelRoute = state.startRoute
    } else {
      currentStack.removeLastOrNull()
    }
  }
}
