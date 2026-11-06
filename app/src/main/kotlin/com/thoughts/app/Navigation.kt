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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.notes.NoteEditorPlaceholderScreen
import com.thoughts.app.ui.notes.NotesScreen
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.shell.AppBottomBar
import com.thoughts.app.ui.shell.TopLevelRoutes
import com.thoughts.app.ui.transform.TransformPromptPlaceholderScreen
import com.thoughts.app.ui.transform.TransformScreen

/**
 * Application shell.
 *
 * A single root Scaffold owns the bottom bar and its navigation-bar inset. Every destination screen
 * owns its own Scaffold and top app bar, so the status bar inset is handled once by the top app bar
 * and the navigation-bar inset once by the bottom bar.
 */
@Composable
fun ThoughtsApp(modifier: Modifier = Modifier) {
  val navigationState = rememberAppNavigationState(startRoute = Notes, topLevelRoutes = TopLevelRoutes)
  val navigator = remember(navigationState) { AppNavigator(navigationState) }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0.dp),
    bottomBar = {
      AppBottomBar(selectedRoute = navigationState.topLevelRoute, onSelect = navigator::switchTo)
    },
  ) { innerPadding ->
    NavDisplay(
      entries =
        navigationState.toDecoratedEntries(
          entryProvider {
            entry<Notes> {
              NotesScreen(
                onOpenSettings = { navigator.push(Settings) },
                onCreateNote = { navigator.push(NoteEditor) },
              )
            }
            entry<Transform> {
              TransformScreen(onContinue = { navigator.push(TransformPrompt) })
            }
            entry<AskAi> { AskAiScreen() }
            entry<Settings> { SettingsScreen(onBack = navigator::goBack) }
            entry<NoteEditor> { NoteEditorPlaceholderScreen(onBack = navigator::goBack) }
            entry<TransformPrompt> { TransformPromptPlaceholderScreen(onBack = navigator::goBack) }
          }
        ),
      onBack = navigator::goBack,
      modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    )
  }
}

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
