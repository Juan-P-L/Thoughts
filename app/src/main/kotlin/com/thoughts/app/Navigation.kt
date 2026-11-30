package com.thoughts.app

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import com.thoughts.app.domain.ai.AskAnswerGenerator
import com.thoughts.app.feature.askai.AskAiViewModel
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.AiRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import com.thoughts.app.domain.setup.ModelSetup
import com.thoughts.app.feature.settings.AppLanguageEntryPoint
import com.thoughts.app.feature.settings.AppLanguageSelection
import com.thoughts.app.feature.settings.IndexSettingsViewModel
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.feature.ai.AiSetupViewModel
import com.thoughts.app.feature.notes.NoteEditorViewModel
import com.thoughts.app.feature.notes.NotesEntryPoint
import com.thoughts.app.feature.notes.NotesViewModel
import com.thoughts.app.feature.transform.TransformPromptViewModel
import com.thoughts.app.feature.transform.TransformSelectionViewModel
import com.thoughts.app.ui.AppLanguageProvider
import com.thoughts.app.ui.TransformPromptRoute
import com.thoughts.app.ui.ai.AiSetupRoute
import com.thoughts.app.ui.askai.AskAiRoute
import com.thoughts.app.ui.notes.NoteEditorRoute
import com.thoughts.app.ui.notes.NotesRoute
import com.thoughts.app.ui.settings.BackupSettingsRoute
import com.thoughts.app.ui.shell.AppBottomBar
import com.thoughts.app.ui.shell.TopLevelRoutes
import com.thoughts.app.ui.transform.TransformRoute
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.launch

/**
 * Application shell.
 *
 * A single root Scaffold owns the bottom bar and its navigation-bar inset. Every destination screen
 * owns its own Scaffold and top app bar, so the status bar inset is handled once by the top app bar
 * and the navigation-bar inset once by the bottom bar. The editor replaces the bottom bar while it
 * is the visible entry.
 */
@Composable
fun ThoughtsApp(
  modifier: Modifier = Modifier,
  summaryGenerator: SelectionSummaryGenerator? = null,
  askGenerator: AskAnswerGenerator? = null,
  libraryReindexer: com.thoughts.app.domain.index.LibraryReindexer? = null,
) {
  val context = LocalContext.current
  val appLanguageStore =
    remember(context) {
      EntryPointAccessors.fromApplication(
        context.applicationContext,
        AppLanguageEntryPoint::class.java,
      ).appLanguageStore()
    }
  // Gate the shell on the first resolved value. The stored choice is independent of the device
  // locale, so composing before it resolves would flash English for an owner who chose Spanish.
  val resolvedLanguage by appLanguageStore.language.collectAsStateWithLifecycle(initialValue = null)
  val language = resolvedLanguage ?: return
  val scope = rememberCoroutineScope()
  val languageSelection = remember(appLanguageStore) { AppLanguageSelection(appLanguageStore) }
  val failedLanguage by languageSelection.failedLanguage.collectAsStateWithLifecycle()

  AppLanguageProvider(language) {
    ThoughtsAppContent(
      language = language,
      onSelectLanguage = { selected -> scope.launch { languageSelection.select(selected) } },
      languageWriteFailed = failedLanguage != null,
      onRetryLanguage = { failedLanguage?.let { selected -> scope.launch { languageSelection.select(selected) } } },
      modifier = modifier,
      summaryGenerator = summaryGenerator,
      askGenerator = askGenerator,
      libraryReindexer = libraryReindexer,
    )
  }
}

@Composable
private fun ThoughtsAppContent(
  language: AppLanguage,
  onSelectLanguage: (AppLanguage) -> Unit,
  languageWriteFailed: Boolean,
  onRetryLanguage: () -> Unit,
  modifier: Modifier = Modifier,
  summaryGenerator: SelectionSummaryGenerator? = null,
  askGenerator: AskAnswerGenerator? = null,
  libraryReindexer: com.thoughts.app.domain.index.LibraryReindexer? = null,
) {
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

  val aiRepositories =
    remember(context) {
      val entryPoint =
        EntryPointAccessors.fromApplication(
          context.applicationContext,
          AiEntryPoint::class.java,
        )
      AiRepositories(
        reindexer = entryPoint.libraryReindexer(),
        modelPacks = entryPoint.modelPackRepository(),
        indexManifest = entryPoint.indexManifestRepository(),
        licenseAcceptance = entryPoint.licenseAcceptanceStore(),
        modelSetup = entryPoint.modelSetup(),
        warmup = entryPoint.aiEngineWarmup(),
        pinnedPacks = entryPoint.pinnedModelPacks(),
        aiRepository = entryPoint.aiRepository(),
        generatedNoteRepository = entryPoint.generatedNoteRepository(),
        summaryGenerator = entryPoint.selectionSummaryGenerator(),
        askGenerator = entryPoint.askAnswerGenerator(),
        llmModelVersion =
          entryPoint.pinnedModelPacks().firstOrNull { it.role == ModelPackRole.LLM }?.version,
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
              val aiViewModel: AiSetupViewModel = viewModel(factory = aiRepositories.factory())
              TransformRoute(
                viewModel = viewModel,
                aiSetupViewModel = aiViewModel,
                onOpenPrompt = { handoff ->
                  navigator.push(
                    TransformPrompt(
                      sourceNoteIds = handoff.sourceNoteIds,
                      presetId = handoff.presetId,
                    ),
                  )
                },
                onOpenAiSetup = { navigator.push(AiSetup) },
              )
            }
            entry<AskAi> {
              val aiViewModel: AiSetupViewModel = viewModel(factory = aiRepositories.factory())
              val aiState by aiViewModel.uiState.collectAsStateWithLifecycle()
              // Idempotent: recomposition and revisits do not rerun the handshake.
              LaunchedEffect(aiState.readiness.ask.isReady) {
                if (aiState.readiness.ask.isReady) aiViewModel.prepare(AiCapability.ASK)
              }
              val askViewModel: AskAiViewModel = viewModel(factory = AskAiViewModel.Factory(askGenerator ?: aiRepositories.askGenerator, repositories.notes))
              DisposableEffect(navigator, askViewModel) {
                navigator.onLeaveAsk = askViewModel::clearSession
                onDispose { navigator.onLeaveAsk = null }
              }
              AskAiRoute(
                viewModel = askViewModel,
                state = aiState,
                language = language,
                onOpenSetup = { navigator.push(AiSetup) },
                onRetryEngine = { aiViewModel.prepare(AiCapability.ASK) },
                onOpenSource = { navigator.push(NoteEditor(it)) },
              )
            }
            entry<Settings> {
              val aiViewModel: AiSetupViewModel = viewModel(factory = aiRepositories.factory())
              val indexViewModel: IndexSettingsViewModel = viewModel(
                factory = IndexSettingsViewModel.Factory(repositories.notes, aiRepositories.indexManifest, libraryReindexer ?: aiRepositories.reindexer),
              )
              BackupSettingsRoute(
                indexViewModel = indexViewModel,
                onBack = navigator::goBack,
                aiSetupViewModel = aiViewModel,
                onOpenAiSetup = { navigator.push(AiSetup) },
                language = language,
                onSelectLanguage = onSelectLanguage,
                languageWriteFailed = languageWriteFailed,
                onRetryLanguage = onRetryLanguage,
              )
            }
            entry<AiSetup> {
              val aiViewModel: AiSetupViewModel = viewModel(factory = aiRepositories.factory())
              AiSetupRoute(viewModel = aiViewModel, onBack = navigator::goBack)
            }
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
              val generatedTitle =
                pluralStringResource(
                  R.plurals.generated_summary_title,
                  key.sourceNoteIds.size,
                  key.sourceNoteIds.size,
                )
              val viewModel: TransformPromptViewModel =
                viewModel(
                  factory =
                    TransformPromptViewModel.Factory(
                      sourceNoteIds = key.sourceNoteIds,
                      presetId = key.presetId,
                      generatedTitle = generatedTitle,
                      language = language.code,
                      llmModelVersion = aiRepositories.llmModelVersion,
                      noteRepository = repositories.notes,
                      aiRepository = aiRepositories.aiRepository,
                      generatedNoteRepository = aiRepositories.generatedNoteRepository,
                      generator = summaryGenerator ?: aiRepositories.summaryGenerator,
                    ),
                )
              TransformPromptRoute(
                viewModel = viewModel,
                language = language,
                onBack = navigator::goBack,
                onOpenNote = { noteId -> navigator.push(NoteEditor(noteId)) },
                onOpenAiSetup = { navigator.push(AiSetup) },
              )
            }
          }
        ),
      onBack = navigator::goBack,
      modifier = Modifier.fillMaxSize().padding(innerPadding).consumeWindowInsets(innerPadding),
    )
  }
}

/** The AI setup ports, resolved once per application and shared by the entry ViewModel factories. */
private data class AiRepositories(
  val reindexer: com.thoughts.app.domain.index.LibraryReindexer,
  val modelPacks: ModelPackRepository,
  val indexManifest: IndexManifestRepository,
  val licenseAcceptance: LicenseAcceptanceStore,
  val modelSetup: ModelSetup,
  val warmup: AiEngineWarmup,
  val pinnedPacks: List<PinnedModelPack>,
  val aiRepository: AiRepository,
  val generatedNoteRepository: GeneratedNoteRepository,
  val summaryGenerator: SelectionSummaryGenerator,
  val askGenerator: AskAnswerGenerator,
  val llmModelVersion: String?,
) {
  fun factory(): AiSetupViewModel.Factory =
    AiSetupViewModel.Factory(
      modelPackRepository = modelPacks,
      indexManifestRepository = indexManifest,
      licenseStore = licenseAcceptance,
      modelSetup = modelSetup,
      warmup = warmup,
      pinnedPacks = pinnedPacks,
    )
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

  // Called before explicit navigation mutates retained stacks; never on composition disposal.
  internal var onLeaveAsk: (() -> Unit)? = null

  fun switchTo(route: NavKey) {
    require(route in state.topLevelRoutes) { "$route is not a top-level route" }
    if (state.currentRoute == AskAi && route != AskAi) onLeaveAsk?.invoke()
    state.topLevelRoute = route
  }

  fun push(route: NavKey) {
    require(route !in state.topLevelRoutes) { "$route is a top-level route; use switchTo" }
    if (state.currentRoute == AskAi) onLeaveAsk?.invoke()
    state.backStacks.getValue(state.topLevelRoute).add(route)
  }

  fun goBack() {
    if (state.currentRoute == AskAi) onLeaveAsk?.invoke()
    val currentStack = state.backStacks.getValue(state.topLevelRoute)
    val currentRoute = currentStack.last()
    if (currentRoute == state.topLevelRoute) {
      state.topLevelRoute = state.startRoute
    } else {
      currentStack.removeLastOrNull()
    }
  }
}
