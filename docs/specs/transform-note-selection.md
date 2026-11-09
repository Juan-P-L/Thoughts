# Feature Implementation Spec: Select notes for Transform

## Source Feature

- `id`: `transform-note-selection`
- `area`: `ai-actions`
- `depends_on`: `note-editor-crud` (`accepted`), `tag-management-and-filtering` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`
- Worktree / branch: `my_thoughts-worktrees/transform-note-selection` / `feature/transform-note-selection`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 1* (inventory the existing JUnit 4, Compose UI test and Compose Preview Screenshot setup), *Step 5* (JVM tests for the pure selection/preset state), *Step 8* (screen-level screenshot states for the selection screen), *Step 9* (Compose behavior tests for select/deselect/select-all, preset choice and navigation) and *Step 11* (320 dp / 1.3x coverage). Deviation: ObjectBox repository tests stay local JVM tests; no new database test surface is needed because this feature adds no persistence.
- `.agents/skills/navigation-3/SKILL.md` - required. Read `references/android/guide/navigation/navigation-3/recipes/passingarguments.md` for the typed `TransformPrompt` route arguments and the basic `ViewModelProvider.Factory` pattern, and `multiple-backstacks.md` for per-entry ViewModel scoping and back behavior. No new back stack is introduced.
- `.agents/skills/jetpack-compose-performance/SKILL.md` - required. Apply *Category 1* (keep selection state local and do not add unstable annotations to models containing `List`/`Set`), *Category 3* (stable primitive `key` and `contentType` for the note list) and *Category 5* (collect the ViewModel `StateFlow` once at the route level; no per-row flow collection).
- `.agents/skills/edge-to-edge/SKILL.md` - required for the sticky bottom action bar. Keep the shell's single-inset rule: the root `Scaffold` owns the navigation-bar inset through `AppBottomBar`; the Transform destination must not add `navigationBarsPadding()` or a second bottom inset. Verify the action bar remains visible above the shell bottom bar at 320 dp / 1.3x.

Workflow skills:

- `.agents/skills/feature-implementer/SKILL.md` - implementation and self-verification.
- `.agents/skills/feature-validator/SKILL.md` - independent validation and evidence review.

Evaluated and not selected:

- `adaptive`: phone-first MVP; no rail, two-pane or list-detail layout is added.
- `android-permissions-security`: no permission, storage, network or credential surface changes.
- `litert-lm`, `litert-runtime`, `ml-kit-genai-prompt-api`: no model load, inference, prompt construction or streaming in this slice.
- `anr-audit-and-fix`, `r8-analyzer`: no heavy background work or release/minification change.
- `android-cli`: reference only for `adb` inspection. Do not start, wipe or reconfigure an emulator.
- No Transform-, preset- or selection-specific skill exists under `.agents/skills/`. Follow `DESIGN.md` and the accepted `docs/specs/home-search.md` / `docs/specs/tag-management-and-filtering.md` patterns.

## Goal

Turn the Transform top-level destination into a real note picker. The user sees the active notes, selects one or more with explicit checkboxes, sees the selected count, chooses exactly one preset from Summarize, Key insights, Action items, Timeline or Generate note, and opens the existing Transform prompt destination with that selection and preset.

This is a UI and ephemeral-state slice. It reuses `NoteRepository.observeActive()`, `TagRepository.observeAll()`, `NoteTagRepository.observeAll()`, the accepted pure `buildNoteList()`/`NoteListItem` shape, the Navigation 3 shell and the existing `TransformPrompt` nested route. It ends at the prompt handoff: no AI job, model call, prompt template, streaming, result preview or save flow is implemented here.

## Non-Goals

- No LLM, LiteRT-LM, MediaPipe, model download, AI readiness, prompt construction, streaming, cancellation, AI Job/Result persistence, generated-note saving or provenance.
- No Summarize, Key insights, Action items, Timeline or Generate note behavior. Presets only record a stable `presetId`.
- No search field or tag filter controls on the Transform selection screen. The Notes tab's session-scoped query and tag filters are independent of this screen (see Selection Semantics).
- No new domain entity, ObjectBox field, schema migration, repository, DAO, index or persisted selection.
- No change to note/tag CRUD, soft delete/undo, autosave, indexing, backup, Settings or Ask AI.
- No new route for the selection screen: the existing top-level `Transform` destination becomes the picker. The existing nested `TransformPrompt` route becomes a typed handoff route.
- No new dependency, permission, network call, telemetry, icon library or emulator reconfiguration.
- No `init.sh` behavior change; it stays the non-blocking startup gate.

## Job Story

When I have several notes and want to reuse them,
I want to choose a few notes and a preset in one place and see exactly how many notes I picked,
so I can move into the Transform prompt with confidence about what the AI will work from.

## Users And Permissions

- Single local app user: can select their own active notes and choose a preset. No accounts, roles, sharing or gated resources exist.
- All note and tag data stays in the app-private ObjectBox database. No permission or network change.
- Developer/agent: can run JVM tests, Compose instrumented tests on the assigned device, the screenshot suite, lint and `./init.sh`.

## Acceptance Scenarios

### Scenario 1: Select, deselect and count

Given active notes A, B and C
When I open Transform and tap A and then B
Then A and B show a checked indicator, the bottom bar says `2 notes selected`, and the primary action reads `Transform (2)` and is enabled.

When I tap A again
Then A becomes unchecked, the bottom bar says `1 note selected`, and the action reads `Transform (1)`.

### Scenario 2: Select all and deselect all

Given active notes A, B and C and no selection
When I tap `Select all`
Then all three rows are checked, the count is `3 notes selected`, and the action reads `Transform (3)`.

When I tap `Deselect all`
Then every row is unchecked, the count is `0 notes selected`, and the action is disabled.

### Scenario 3: Preset chips

Given I am on Transform
When the screen renders
Then all five preset chips are present and horizontally scrollable, and `Summarize` is selected by default.

When I tap `Key insights` and then `Timeline`
Then exactly one chip is selected at a time, the latest choice wins, and the selected chip shows a check icon in addition to its selected color.

### Scenario 4: Handoff to the Transform prompt

Given I selected A and C and chose `Key insights`
When I tap `Transform (2)`
Then the nested Transform prompt destination opens, shows `2 notes selected` and `Key insights`, and no AI work starts.

When I press back
Then I return to the Transform selection screen with A and C still selected and `Key insights` still chosen.

### Scenario 5: Empty and loading states

Given the library has no active notes
When I open Transform
Then the screen shows a localized empty state, `0 notes selected`, and a disabled `Transform (0)` action; the preset chips remain visible and selectable.

Given the repository has not emitted yet
Then the screen shows a localized loading indicator instead of an empty state.

### Scenario 6: Selected note deleted elsewhere

Given note A is selected on Transform
When A is soft-deleted or purged from the Notes tab or another writer
Then the observation flow removes A from the list, A is removed from the selection, and the count and action update.

### Scenario 7: Notes search and tag filters stay independent

Given the Notes tab has an active search query and/or tag filter
When I switch to Transform
Then Transform lists all active notes, not only the Notes tab's filtered result; the Notes query and filter state are unchanged when I return to Notes.

### Scenario 8: Back and recreation

Given I am on the Transform selection screen
When I press system back
Then the shell returns to Notes, as before.

Given I selected notes and opened the Transform prompt
When the activity is recreated
Then the prompt route and its selection/preset arguments are restored.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json` - one-feature workflow, accepted dependencies, verification items and current Transform-first state.
- `CONTEXT.md`, `docs/domain-model.md`, `docs/build-brief.md`, `docs/technical-discovery.md`, `DESIGN.md`, `ARCHITECTURE.md` - Transform Preset terminology, AI Job fields (`sourceNoteIds`, `presetId`), the Transform Selection component, package boundaries and verification surfaces.
- `docs/specs/app-navigation-shell.md`, `docs/specs/note-editor-crud.md`, `docs/specs/tag-management-and-filtering.md`, `docs/specs/home-search.md` - accepted shell, note list, tag observation and search patterns.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt`, `NavigationKeys.kt` - top-level `Transform` route, nested `TransformPrompt` placeholder, per-entry ViewModel scoping, bottom-bar visibility and back dispatch.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformScreen.kt`, `TransformPromptPlaceholderScreen.kt` - current placeholders to replace/extend.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/{NotesViewModel,NotesUiState,NoteListBuilder,NotesEntryPoint}.kt` - active-note/tag/link observation, `NoteListItem`, `buildNoteList`, session-scoped state and Hilt entry point.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/{NotesScreen,NotesRoute,NoteCard,TagLabel,TagFilterRow}.kt` - stateless screen pattern, card/tag rendering, explicit DESIGN.md colors and test tags.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/{NoteRepository,TagRepository,NoteTagRepository}.kt`, `domain/model/{Note,AiJob,Tag,NoteTag}.kt` - observation and handoff model fields.
- `app/src/main/kotlin/com/thoughts/app/ui/theme/{Color,Theme,Type,Shape}.kt` - available color roles; there is no `tertiaryContainer`, so AI chips use the explicit `tertiary`/`onTertiary` pair or `surfaceContainerHigh`.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml`, `res/drawable/ic_*.xml` - all copy is localized; `ic_transform`, `ic_check`, `ic_arrow_back` already exist.
- `app/src/androidTest/kotlin/com/thoughts/app/{navigation/AppNavigationTest,notes/NotesTestEntryPoint,notes/TagManagementTest}.kt` - navigation coverage, test cleanup/seeding and the current `transform_continue` dependency.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/{AppShellScreenshotTest,NotesScreenshotTest}.kt` - Compose Preview Screenshot Testing pattern and current Transform preview.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/{NotesViewModelTest,FakeNoteRepository,FakeTagRepository,FakeNoteTagRepository}.kt` - ViewModel test and fake patterns.
- `app/build.gradle.kts`, `scripts/gw.sh`, `init.sh` - no dependency or build change is needed.

### Existing Patterns To Follow

- Single `:app` module; `ui` owns Compose, `feature` owns ViewModels/UI state, `domain` stays pure Kotlin, repositories are the only writers.
- The Transform destination uses the Navigation 3 basic ViewModel factory, scoped by `rememberViewModelStoreNavEntryDecorator()`; no `hilt-navigation-compose`.
- `NoteRepository.observeActive()`, `TagRepository.observeAll()` and `NoteTagRepository.observeAll()` are revision-counter flows; the pure `buildNoteList()` combines them in one O(n + m) pass.
- Screens are stateless; a `*Route` wrapper collects the ViewModel state. All user-visible copy exists in `values/` and `values-es/`.
- Selection is never color-only; `FilterChip`/rows pair color with a check/checkbox indicator.
- The root shell owns the navigation-bar inset; destination `Scaffold`s handle the status bar and must not add a second bottom inset.
- Tests: JUnit 4 + `kotlinx-coroutines-test` for JVM; Compose `createAndroidComposeRule` for instrumented; Compose Preview Screenshot Testing with `updateDebugScreenshotTestDefaultTestSuite` / `testDebugScreenshotTestDefaultTestSuite`.

### Current Gaps

- `TransformScreen` is a static placeholder with a `Continue` button and no data.
- `TransformPrompt` is a `data object`; it carries no selection or preset.
- There is no Transform ViewModel, selection state, preset catalog, selectable note row, preset chips, selected-count bottom bar or Transform test suite.
- The existing `AppNavigationTest` clicks `transform_continue`; `AppShellScreenshotTest` calls `TransformScreen(onContinue = {})`; both must be updated.
- No EN/ES strings exist for presets, select-all, selected count or the Transform action.

## Technical Approach

### State and data flow

Add `feature/transform/TransformSelectionViewModel`, scoped to the Transform `NavEntry`, with a `Factory` matching the existing Navigation 3 recipe. It combines:

- `noteRepository.observeActive()`,
- `tagRepository.observeAll()`,
- `noteTagRepository.observeAll()`,
- its own `MutableStateFlow<Set<Long>>` selection,
- its own `MutableStateFlow<TransformPreset>` preset.

It calls `buildNoteList(notes, tags, links, selectedTagIds = emptySet(), query = "")` to obtain the active notes in repository `updatedAt` order with their tags. It never writes to a repository and never reads the Notes tab's ViewModel.

```kotlin
enum class TransformPreset(val id: String) {
  SUMMARIZE("summarize"),
  KEY_INSIGHTS("key_insights"),
  ACTION_ITEMS("action_items"),
  TIMELINE("timeline"),
  GENERATE_NOTE("generate_note");

  companion object {
    val DEFAULT = SUMMARIZE
    fun fromId(id: String): TransformPreset? = entries.firstOrNull { it.id == id }
  }
}

data class TransformHandoff(val sourceNoteIds: List<Long>, val presetId: String)

data class TransformSelectionUiState(
  val notes: List<NoteListItem> = emptyList(),
  val selectedNoteIds: Set<Long> = emptySet(),
  val preset: TransformPreset = TransformPreset.DEFAULT,
  val isLoading: Boolean = true,
) {
  val selectedCount: Int get() = selectedNoteIds.size
  val canTransform: Boolean get() = selectedCount > 0
  val allSelected: Boolean get() = notes.isNotEmpty() && notes.all { it.note.id in selectedNoteIds }
}
```

The ViewModel publishes the effective selection after intersecting it with the current note ids, and writes the pruned set back to its source flow, mirroring `NotesViewModel`'s stale-tag pruning; use `distinctUntilChanged()` after the mapping. `toggleNote(id)` ignores ids not currently listed. `selectAll()` selects every currently listed active note. `deselectAll()` clears the selection. `selectPreset(preset)` replaces the single choice. `handoff()` returns `null` when nothing is selected; otherwise it returns the selected ids in rendered list order plus `preset.id`.

### Selection semantics

- Selection is a `Set<Long>` keyed by `Note.id`; it is not persisted and does not touch `Note.updatedAt`, `IndexState`, tags or the database.
- Select/deselect: tapping a row or its checkbox toggles that note.
- Select all: selects every note currently rendered in the Transform list (today, every active note). Notes that arrive later stay unselected until `Select all` is tapped again.
- Deselect all: clears the entire selection, including any note not currently on screen.
- Deleted notes are pruned automatically by the observation flow; a selected note that becomes soft-deleted or purged disappears from the count and action.
- The selection lives in the Transform `NavEntry` ViewModel. It survives tab switches, the prompt push/pop and activity recreation. A process restart recreates the ViewModel with no selection; this is the same session-scoped limitation as the accepted Notes tag filters and is documented.
- The Notes tab's search query and tag filters are deliberately not read here. Transform always lists all active notes, and changing the Transform selection does not change the Notes query or filters. This keeps the two top-level destinations independent and avoids duplicating the Home search/filter UI. Filtered selection is a possible follow-up, not part of this slice.

### Preset semantics

- Five presets, exactly as `DESIGN.md` and the feature contract list: Summarize, Key insights, Action items, Timeline, Generate note.
- Single choice. `Summarize` is the default. Tapping the selected chip keeps it selected; there is no "no preset" state.
- The stable ids are `summarize`, `key_insights`, `action_items`, `timeline`, `generate_note`. The route carries the id string, matching `AiJob.presetId`; later features map `summarize` to `AiAction.SUMMARIZE`, the three middle ids to `AiAction.PRESET`, and `generate_note` to `AiAction.GENERATE`. No prompt template or AI action is created here.
- Presets do not depend on the selected count; only the primary action is disabled at zero.

### Handoff and navigation

- Change `NavigationKeys.kt` from `data object TransformPrompt` to
  `@Serializable data class TransformPrompt(val sourceNoteIds: List<Long>, val presetId: String) : NavKey`.
  `List<Long>` and `String` are serializable; the route is bundle/saveable-state friendly and survives activity recreation.
- `Navigation.kt` creates `TransformSelectionViewModel` in `entry<Transform>` with the existing `NotesRepositories` (`notes`, `tags`, `noteTags`) and pushes `TransformPrompt(ids, presetId)` only when `handoff()` is non-null. `entry<TransformPrompt> { key -> TransformPromptScreen(key.sourceNoteIds, key.presetId, onBack = navigator::goBack) }`.
- The prompt screen is the existing nested destination, not a new top-level destination. It shows the handoff count and preset label, plus a localized "prompt and generated preview arrive in later AI features" body. It does not load notes, construct prompts, call a model, stream or save.
- Back from the prompt pops to the Transform selection screen; the Transform ViewModel is still alive, so selection and preset remain. Back on the Transform root keeps the shell's "exit through home" behavior (Notes). The bottom bar remains visible on both Transform screens, with Transform selected.
- The bottom action is the only way to leave the selection screen forward. It is disabled at zero and guarded in the route, so a deletion race cannot push an empty handoff.

### UI, design and accessibility

`ui/transform/TransformScreen.kt` becomes a stateless selection screen:

- `Scaffold` with a `TopAppBar` titled `transform_title`; `contentWindowInsets = WindowInsets(0.dp)` so the root shell keeps ownership of the navigation-bar inset. The top app bar handles the status bar.
- Apply the Scaffold `innerPadding` once on the content `Column` and `consumeWindowInsets(innerPadding)`; the `LazyColumn` gets only horizontal/bottom content padding so the top inset is not applied twice.
- Fixed header above the list: a `Preset` label plus a small `On-device` badge (`surfaceContainerHigh` fill, `tertiary` text), a horizontally scrollable `TransformPresetRow`, and a `FlowRow`/`Row` of `Select all` and `Deselect all` `TextButton`s. `Select all` is enabled when there are notes and not all are selected; `Deselect all` is enabled when the selection is non-empty.
- `LazyColumn` of `SelectableNoteRow` items, keyed by `note.id`, `contentType = "transform_note_row"`, 12 dp gaps and 16 dp horizontal padding. Loading shows a centered spinner plus `transform_loading`; no notes shows the localized empty state; otherwise the list.
- Sticky bottom action bar inside the destination `Scaffold`: a `Surface` with a stacked selected-count text and a full-width 48 dp primary action. The action uses the AI tertiary fill (`tertiary`/`onTertiary`), `ic_transform` as a decorative leading icon, and the text `Transform (%1$d)`. It is disabled at zero with `surfaceContainerHigh`/`onSurfaceVariant` disabled colors. The stacked layout keeps the count and action readable at 320 dp and 1.3x/2x font scale.
- `SelectableNoteRow`: full-width `Surface` with `surfaceContainer` fill, 24 dp radius, title, two-line excerpt, up to three display-only `TagLabel`s plus `+N`, and a `Checkbox` with `onCheckedChange = null`. The row uses `Modifier.toggleable(value, onValueChange, role = Role.Checkbox)` and `semantics(mergeDescendants = true)`, so TalkBack reads the title, excerpt, tags and checked state as one item. Selected rows add a `primary` border plus the checkbox; selection is never color-only. Minimum row height is at least 48 dp (target 72 dp).
- `TransformPresetRow`: non-lazy `Row` with `horizontalScroll`, five `FilterChip`s. Selected chips use `tertiary`/`onTertiary` plus `ic_check`; unselected chips use `surfaceContainerHigh`/`tertiary`. Labels are single-line with ellipsis and keep their full text in semantics. Chips retain the Material 48 dp touch target.
- `TransformPromptScreen` (renamed from `TransformPromptPlaceholderScreen`): top app bar with back, a `surfaceContainer` summary card showing the plural selected count and `Preset: <label>` (resolved with `TransformPreset.fromId(presetId) ?: TransformPreset.DEFAULT`), and the placeholder body. `contentWindowInsets = WindowInsets(0.dp)`.
- All icon-only controls keep content descriptions (`action_back`); decorative icons use `contentDescription = null`. The on-device badge and preset labels are text, not icon-only. The badge is informational only; it does not claim model readiness, which belongs to `ai-readiness-states`.

### Stable test tags

- Transform: `transform_screen`, `transform_preset_row`, `transform_preset_chip`, `transform_select_all`, `transform_deselect_all`, `transform_note_row`, `transform_selected_count`, `transform_action`, `transform_empty_title`, `transform_on_device`, `transform_loading`.
- Prompt: `transform_prompt_screen`, `transform_prompt_context`, `transform_prompt_preset`.
- Do not add dynamic per-id test tags; select rows by `hasTestTag("transform_note_row") and hasText(title)`.

### Strings (EN / ES)

Add to `values/strings.xml` and `values-es/strings.xml`; keep `transform_title` and `transform_prompt_title` as they are. Remove `transform_headline`, `transform_body` and `transform_continue` after updating their call sites.

| Key | EN | ES |
| --- | --- | --- |
| `transform_presets_label` | Preset | Preset |
| `transform_preset_summarize` | Summarize | Resumir |
| `transform_preset_key_insights` | Key insights | Ideas clave |
| `transform_preset_action_items` | Action items | Tareas |
| `transform_preset_timeline` | Timeline | Cronología |
| `transform_preset_generate_note` | Generate note | Generar nota |
| `transform_select_all` | Select all | Seleccionar todo |
| `transform_deselect_all` | Deselect all | Deseleccionar todo |
| `transform_action` | Transform (%1$d) | Transformar (%1$d) |
| `transform_on_device` | On-device | En el dispositivo |
| `transform_empty_title` | No notes to transform | No hay notas para transformar |
| `transform_empty_body` | Create a note first, then come back to choose it. | Crea una nota primero y vuelve para elegirla. |
| `transform_loading` | Loading notes | Cargando notas |
| `transform_prompt_preset` | Preset: %1$s | Preset: %1$s |
| `transform_prompt_body` | The prompt and generated preview arrive in later AI features. | El prompt y la vista previa generada llegan en próximas funciones de IA. |

`transform_selected_count` is a plural: EN `one` = `%d note selected`, `other` = `%d notes selected`; ES adds `one` = `%d nota seleccionada`, `many` = `%d notas seleccionadas`, `other` = `%d notas seleccionadas`.

### Test plan

- **JVM `TransformSelectionViewModelTest`:** loads active notes and tags in `updatedAt` order; toggles one note on/off; selects all and deselects all; prunes a selected note after soft-delete/purge; keeps the selection for surviving notes across live updates; defaults to Summarize and enforces a single choice; `handoff()` returns ids in rendered order plus the preset id and returns `null` when empty.
- **JVM `TransformPresetTest`:** ids are stable, `fromId` round-trips every entry, an unknown id returns `null`, and the default is Summarize.
- **Compose `TransformSelectionTest`:** the five cases listed in the Verification Plan, using `clearLibrary()` and repository seeding. The preset row is horizontally scrollable, so call `performScrollTo()` before clicking a chip that may be off-screen; assert all five chips exist with `onAllNodesWithTag("transform_preset_chip")`.
- **Screenshot `TransformSelectionScreenshotTest`:** default light, default dark, two selected with Key insights, empty, 320 dp/1.3x, and the prompt summary. Regenerate references and commit only the changed/new PNGs.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/NavigationKeys.kt` - modify; `TransformPrompt` becomes a serializable data class carrying `sourceNoteIds` and `presetId`.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - modify; create the Transform ViewModel, pass the existing repositories, push the typed prompt route, render the prompt with its arguments.
- `app/src/main/kotlin/com/thoughts/app/feature/transform/TransformPreset.kt` - create; five stable ids, default, `fromId`.
- `app/src/main/kotlin/com/thoughts/app/feature/transform/TransformSelectionUiState.kt` - create; UI state, derived count/action flags and `TransformHandoff`.
- `app/src/main/kotlin/com/thoughts/app/feature/transform/TransformSelectionViewModel.kt` - create; observation, selection/preset commands, pruning, handoff, factory.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformScreen.kt` - modify; replace the placeholder with the stateless selection screen and sticky action bar.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformRoute.kt` - create; stateful wrapper and handoff callback.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformPresetRow.kt` - create; preset chips, label mapping and on-device badge.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/SelectableNoteRow.kt` - create; checkbox row with tags and selected state.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformPromptScreen.kt` - create/rename from `TransformPromptPlaceholderScreen.kt` (delete the old placeholder file); show count and preset, keep the back action.
- `app/src/main/res/values/strings.xml`, `app/src/main/res/values-es/strings.xml` - modify; add preset/selection/prompt strings and plurals, remove unused `transform_headline`, `transform_body`, `transform_continue`.
- `app/src/main/res/drawable/ic_transform.xml`, `ic_check.xml`, `ic_arrow_back.xml` - reuse; no new drawable is expected.
- `app/src/test/kotlin/com/thoughts/app/feature/transform/TransformSelectionViewModelTest.kt` - create; observation, toggle, select-all, deselect-all, pruning, preset, handoff.
- `app/src/test/kotlin/com/thoughts/app/feature/transform/TransformPresetTest.kt` - create; ids, default and `fromId`.
- `app/src/androidTest/kotlin/com/thoughts/app/transform/TransformSelectionTest.kt` - create; the three required verification items plus empty state, independence from Notes filters, handoff and back.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - modify; replace the `transform_continue` cases with selection + action handoff and keep recreation/back coverage.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/TransformSelectionScreenshotTest.kt` - create; light, dark, selected, empty, 320 dp/1.3x and prompt previews.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` - modify; update the Transform preview call to the new stateless screen.
- `app/src/screenshotTestDefaultDebug/reference/` - generated; commit changed/new references.
- `ARCHITECTURE.md` - update; Transform selection state ownership, handoff route and no-AI boundary.
- `docs/domain-model.md` - update; selection is ephemeral and the handoff maps to the existing `AiJob.sourceNoteIds`/`presetId`.
- `docs/technical-discovery.md` - update; Transform selection observation and route-argument handoff.
- `docs/risks-and-open-questions.md` - update; session-scoped selection, independent Notes filters and the placeholder prompt boundary.
- `PROGRESS.md`, `feature_list.json` - implementer/validator only; status and evidence.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/objectbox-models/default.json`, `AndroidManifest.xml`, backup rules, `init.sh` - expected **no change**.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` - Transform Selection, Note Card selected state, Primary/AI Action Button, AI Badge, Layout, Accessibility Baseline; `docs/design/concepts/stitch/flow/2._transform_note_selection.html` and `2b._transform_select_all_state.html` are inspiration for the selectable cards and sticky `Transform (n)` dock, not a pixel spec.
- Screens or states affected: Transform loading, empty, populated unselected, one/two/all selected, preset default/alternate, 320 dp/1.3x, light/dark; prompt handoff summary.
- Token rules: AI presets and the Transform action use `tertiary`/`onTertiary`; unselected presets use `surfaceContainerHigh`/`tertiary`; selected rows use `surfaceContainer` plus a `primary` border and checkbox; the on-device badge uses `surfaceContainerHigh`/`tertiary`. Never use Material baseline lavender/pink roles.
- Accessibility: 48 dp minimum targets, checkbox + border/check (not color-only), merged row semantics, localized content descriptions, no fixed-height text containers, single-line ellipsis with full semantics labels.
- New design artifact required: no; the component and states are already defined. The only additions are the exact selection copy and the prompt handoff summary.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - record the Transform selection ViewModel, its repository observation, session-scoped selection/preset, typed prompt route arguments and the explicit no-AI boundary.
- `docs/domain-model.md`: update - add the "Select Notes for Transform" scenario and state that selection is ephemeral; the later AI Job consumes `sourceNoteIds` and `presetId`.
- `docs/technical-discovery.md`: update - record that Transform selection reuses `observeActive()`/tag revision flows and `buildNoteList()`, and that the handoff is route arguments rather than a persisted job.
- `docs/risks-and-open-questions.md`: update - record session-scoped selection, independent Notes filters and the placeholder prompt.
- `DESIGN.md`, `CONTEXT.md`, `docs/build-brief.md`: not needed - the Transform Selection component, terms and product scope already exist.
- `AGENTS.md`, `CONSTRAINTS.md`: not needed - workflow, startup and repo-wide rules do not change.

## Risks And Mitigations

- **Selection is lost on process death.** It is ViewModel state, like the accepted Notes tag filters. Mitigation: document the limit; activity recreation and prompt back are covered. Do not add `SavedStateHandle` or DataStore in this slice.
- **Transform does not reuse Home search/tag filters.** A user with many notes cannot narrow the picker. Mitigation: keep the slice small and independent; record filtered selection as a follow-up. This is a product boundary, not a blocker.
- **Two stacked bottom bars.** The Transform action bar sits above the shell bottom bar, consuming vertical space. Mitigation: stack the count and full-width action, use 16 dp padding, verify 320 dp/1.3x, and do not add a second navigation-bar inset.
- **Large selection in route arguments.** Up to 2,000 note ids is a small serialized list. Mitigation: keep ids only, not titles or bodies; if this ever becomes a limit, move the handoff to a shared holder.
- **Stale selected id at the prompt.** A note can be deleted after the prompt is pushed. Mitigation: the selection screen prunes deletions; later AI features must resolve ids against the repository and handle missing notes. No AI job is created here.
- **Placeholder prompt scope creep.** The prompt screen must stay a summary, not grow a prompt field or model call. Mitigation: explicit non-goals and validator checklist item.

## Implementation Plan

1. Load the required skills; run `./init.sh` from Git Bash and confirm the green baseline.
2. Add `TransformPreset`, `TransformSelectionUiState` and `TransformSelectionViewModel` with JVM tests for selection, select-all/deselect-all, pruning, preset and handoff.
3. Add the typed `TransformPrompt` route and wire `TransformSelectionViewModel`/`TransformPromptScreen` through `Navigation.kt`; keep the existing per-entry ViewModel scoping.
4. Implement `TransformScreen`, `TransformPresetRow` and `SelectableNoteRow` with the documented tokens, test tags, semantics and sticky action bar.
5. Add EN/ES strings, remove the unused placeholder copy, and update the existing Transform preview and navigation tests.
6. Add `TransformSelectionTest` for select/deselect/select-all, presets, bottom action count, empty state, Notes-filter independence, handoff and back.
7. Generate and compare screenshot references; run unit, connected, screenshot and lint verification.
8. Update durable docs and record evidence; leave `feature_list.json` status to the orchestrator/validator.

## Implementation Tasks

- [x] Run `./init.sh` and record the green baseline.
- [x] Add `TransformPreset`, `TransformSelectionUiState` and `TransformSelectionViewModel` with JVM coverage.
- [x] Replace the `TransformPrompt` data object with the typed selection/preset route and wire it in `Navigation.kt`.
- [x] Implement the stateless selection screen, preset row, selectable note row and sticky action bar.
- [x] Implement the prompt handoff summary screen without AI, prompt construction or generation.
- [x] Add EN/ES strings and remove the unused placeholder strings.
- [x] Update `AppNavigationTest`, `AppShellScreenshotTest` and add `TransformSelectionTest`.
- [x] Add screenshot previews and regenerate references (not committed).
- [x] Run unit, connected, screenshot and lint verification; capture evidence.
- [x] Update `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json` (status/evidence by the implementer/validator).

## Implementation Notes

- `TransformScreen` uses `FlowRow` for the Select all / Deselect all actions so they wrap at
  320 dp / 1.3x, and a non-lazy horizontally scrollable `Row` for the five preset chips.
- The first build let ObjectBox refresh the model file for line-ending reasons and created
  `app/objectbox-models/default.json.bak`; the backup was removed and
  `git diff --exit-code -- app/objectbox-models/default.json` stays 0. No schema or index change.
- The screenshot engine logged a slow-render warning for the updated `AppShellScreenshotTest`
  Transform preview, but all references were generated and comparison passed.
- Lint reports 0 errors / 12 warnings (dependency-update warnings, the pre-existing `NotesScreen`
  modifier warning, `DataExtractionRules`, `ObsoleteSdkInt` and one path-aliased backup-manifest
  warning); no new warning comes from the Transform sources.

## Verification Plan

Use Git Bash for every Gradle command. Redirect output to a log file and inspect the tail; never pipe `gradlew` through PowerShell. Apply a 600 s timeout at the call site (do not use the Windows `timeout` utility). Do not start, wipe or reconfigure an emulator; use the assigned device via `ANDROID_SERIAL`.

- **Baseline:** `./init.sh` exits `0` and prints `Baseline verification passed.`; it remains `gradlew --version` + `assembleDebug` and starts no long-running process.
  ```bash
  bash ./init.sh > /tmp/thoughts-transform-init.log 2>&1; code=$?; tail -n 80 /tmp/thoughts-transform-init.log; exit $code
  ```
- **JVM tests:** `bash scripts/gw.sh :app:testDebugUnitTest` exits `0`; expected suites include `TransformSelectionViewModelTest` and `TransformPresetTest`, plus the existing notes suites.
  ```bash
  bash scripts/gw.sh :app:testDebugUnitTest > /tmp/thoughts-transform-unit.log 2>&1; code=$?; tail -n 200 /tmp/thoughts-transform-unit.log; exit $code
  ```
- **Compose UI (required for all three verification items):** with the assigned device online:
  ```bash
  adb devices
  export ANDROID_SERIAL=<assigned-serial>
  bash scripts/gw.sh :app:connectedDebugAndroidTest > /tmp/thoughts-transform-connected.log 2>&1; code=$?; tail -n 240 /tmp/thoughts-transform-connected.log; exit $code
  ```
  Expected: `AppNavigationTest` and the new `TransformSelectionTest` report `failures=0`. `TransformSelectionTest` calls `clearLibrary()` from `com.thoughts.app.notes` in `@Before`/`@After` and seeds through `notesRepository()`, `tagRepository()` and `noteTagRepository()`; `AppNavigationTest` seeds one note before its Transform handoff cases. At minimum:
  - `selectsDeselectsAndSelectsAllNotes` proves selection, deselection, select-all, deselect-all, the count text and `Transform (n)`.
  - `presetChipsAreVisibleAndSingleChoice` proves all five chips exist, default `Summarize`, and single-choice switching.
  - `transformActionOpensPromptWithSelectionAndPreset` proves the handoff and back preservation.
  - `transformSelectionIsIndependentOfNotesFilters` proves a Notes tag filter does not hide Transform notes and is preserved on return.
- **Screenshot suite:** generate and compare references.
  ```bash
  bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-transform-screenshot-update.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-transform-screenshot-update.log; exit $code
  bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-transform-screenshot-test.log 2>&1; code=$?; tail -n 200 /tmp/thoughts-transform-screenshot-test.log; exit $code
  ```
  Expected: new Transform selection light/dark/selected/empty/320 dp/1.3x references and the prompt summary; comparison passes.
- **Lint:** `bash scripts/gw.sh :app:lintDebug` exits `0` with no new errors (known warnings may remain).
  ```bash
  bash scripts/gw.sh :app:lintDebug > /tmp/thoughts-transform-lint.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-transform-lint.log; exit $code
  ```
- **Scope guards:**
  ```bash
  git diff --exit-code -- app/objectbox-models/default.json
  git diff --check
  ```
- No persistent E2E framework exists (no UI Automator/Appium; `init.sh` must stay non-blocking). Compose instrumented tests plus the screenshot suite are the flow-level coverage for this slice.

## Evidence To Capture

- `./init.sh` exit status and the `Baseline verification passed.` line.
- `:app:testDebugUnitTest` result lines and the new `TransformSelectionViewModelTest` / `TransformPresetTest` names.
- `:app:connectedDebugAndroidTest` XML counts for `AppNavigationTest` and `TransformSelectionTest`, naming the select/deselect/select-all, preset, handoff, empty and Notes-filter-independence cases.
- Screenshot comparison output and the committed reference paths under `app/src/screenshotTestDefaultDebug/reference/`.
- Lint result (0 errors; list any new warnings).
- `git diff --exit-code -- app/objectbox-models/default.json` and `git diff --check` results.
- Confirmation that no AI/model/network/dependency/permission/backup/`init.sh` change was introduced.
- `feature_list.json` evidence and the `PROGRESS.md` session log, including any deviation from this spec.

## Validator Checklist

- [ ] Implementer and validator loaded `testing-setup`, `navigation-3`, `jetpack-compose-performance` and `edge-to-edge`.
- [ ] Scope stays inside Transform selection, preset choice and the prompt handoff: no inference, model download, streaming, prompt construction, result preview, save/discard, provenance, search/filter UI or new persistence.
- [ ] The Transform destination observes active notes and tag/link revisions; selection is keyed by `Note.id`, not title, and survives tab switches, prompt back and activity recreation; process-death reset is documented.
- [ ] Select, deselect, select-all and deselect-all work; deleted notes are pruned; the count and `Transform (n)` action reflect the current selection; the action is disabled at zero.
- [ ] All five presets are visible/scrollable, localized, single-choice and default to Summarize; selection uses a check icon, not color alone.
- [ ] The action pushes `TransformPrompt(sourceNoteIds, presetId)` in rendered order and does not start any AI work; back preserves the selection and preset.
- [ ] Notes search/tag filters do not affect the Transform list, and Transform selection does not change the Notes state.
- [ ] Touch targets are at least 48 dp; rows merge semantics and expose checked state; icons have content descriptions or are decorative; 320 dp/1.3x has no clipping.
- [ ] EN/ES strings exist for every new string; unused placeholder copy is removed; no new icon or dependency is added.
- [ ] `TransformSelectionTest` covers the three required verification items and `AppNavigationTest` remains green; screenshot references are regenerated and committed.
- [ ] No ObjectBox schema/index, dependency, permission, network, backup or `init.sh` change.
- [ ] `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json` reflect the implemented behavior and evidence.
- [ ] `feature_list.json` was not advanced to `passing`/`accepted` without the required evidence.
