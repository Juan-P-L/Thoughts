# Feature Implementation Spec: Add the app navigation shell

## Source Feature

- `id`: `app-navigation-shell`
- `area`: `app-shell`
- `depends_on`: `bootstrap-android-project` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/navigation-3/SKILL.md` - the shell is built directly on Navigation 3 (`1.0.1`). Read
  `references/android/guide/navigation/navigation-3/recipes/multiple-backstacks.md` (one back stack per
  top-level destination, "exit through home", `SaveableStateHolder`/ViewModelStore decorators) and
  `recipes/common-ui.md` (bottom `NavigationBar` + `NavDisplay` inside a `Scaffold`). The `basic` /
  `basicdsl` recipes are the fallback if the 1.0.1 API differs from the recipe set.
- `.agents/skills/edge-to-edge/SKILL.md` - the shell owns the system-bar insets for a new bottom
  navigation bar inside a single-Activity `enableEdgeToEdge` app. Apply its *Step 3* inset rules, the
  bottom-bar contrast rule (`isNavigationBarContrastEnforced = false`), and its checklist. Do not
  re-plan edge-to-edge from scratch; the app already calls `enableEdgeToEdge()`.
- `.agents/skills/testing-setup/SKILL.md` - required for the Compose navigation test and the screenshot
  test the feature's verification list demands. Read
  `references/android/studio/preview/compose-screenshot-testing-with-testsuites.md` (AGP `9.5.1`
  qualifies for test-suite screenshot testing). Follow Steps 8-11 for screen-level screenshot and
  navigation-behavior coverage.

Evaluated and not selected:

- `.agents/skills/adaptive/SKILL.md` - deferred. The MVP is phone-only: `DESIGN.md` mandates three
  bottom destinations, no navigation rail, and no two-pane/list-detail layout before the tablet slice.
  Its state-preservation rule ("never add `android:configChanges` / `screenOrientation`") is still
  binding and is stated in *Technical Approach* below.
- `.agents/skills/navigation-event/SKILL.md` - not selected. `Navigation 3` already provides back
  handling; the skill itself says to use Nav3's built-in back support instead of low-level
  `NavigationBackHandler` wiring. No custom gesture interception or nested dispatcher owners are added.

## Goal

Replace the single placeholder destination with a stable application shell. After this feature the app
launches into a Notes destination, exposes Transform and Ask AI as peer top-level destinations in a
Material 3 bottom navigation bar, and exposes Settings plus the future editor and transform-prompt
screens as nested destinations that push and pop on their destination's own back stack.

The shell must survive tab switching, configuration changes and process death, return the user to the
previous screen on back, and be verifiable with a Compose navigation test plus a screenshot test of the
empty shell. Every destination shows placeholder content only; no note data, domain model, ViewModel,
repository, or AI code is introduced.

## Non-Goals

- No notes list data, empty-state logic beyond static copy, search, tags, or editor behavior
  (`note-editor-crud`, `home-search`, `tag-management-and-filtering`).
- No real editor or transform-prompt UI, no selection flow, no AI action wiring
  (`note-editor-crud`, `transform-note-selection`, `summarize-selection`).
- No AI readiness, model setup, settings sections, or diagnostics (`ai-settings-and-diagnostics`).
- No adaptive navigation rail, tablet/foldable two-pane layout, deep links, or predictive-back
  custom animation (`adaptive`, later slices).
- No new permissions, network access, backend, accounts, sync, or telemetry.
- No fourth bottom-navigation item: Settings must not be added to the bottom bar.
- No new navigation or UI test harness beyond what the two required tests need (no UI Automator, no
  Dropshots unless the sanctioned fallback below is triggered).
- No change to `init.sh` behavior.

## Job Story

When I open Thoughts and move between capturing notes, transforming a selection, and asking the library
a question,
I want each area to be one tap away and to keep its own place when I switch,
so I can move through the product without losing context or wondering where I am.

## Users And Permissions

- Single local app user: can reach every destination; no accounts, roles, or gated areas.
- Settings is reachable from the Notes top app bar only; it is not a bottom-navigation destination.
- Permissions unchanged from `bootstrap-android-project`: no `INTERNET`, `allowBackup="false"`; the
  shell adds no capability and performs no I/O.
- Developer/agent: can run the Compose navigation test, the screenshot suite, and `./init.sh`.

## Acceptance Scenarios

### Scenario 1: Launch lands on Notes

Given the app is installed and no saved navigation state exists
When the launcher activity starts
Then the Notes destination is shown with the three-destination bottom bar, the Notes item selected, the
"No notes yet" empty state, and the "New note" action.

### Scenario 2: Top-level destinations are reachable

Given the app is on Notes
When I tap Transform, then Ask AI, then Notes in the bottom bar
Then each destination's screen is shown, exactly one bottom-bar item is selected at a time, and the
selection always matches the visible screen.

### Scenario 3: Settings pushes and pops

Given the app is on Notes
When I tap the Settings action in the Notes top app bar
Then the Settings screen is shown with a back action, the bottom bar still shows Notes selected, and
pressing back returns to Notes.

### Scenario 4: Nested screens push inside their destination

Given the app is on Notes
When I tap "New note"
Then the editor placeholder is pushed on the Notes back stack; when I press back I return to Notes.
Given the app is on Transform
When I tap "Continue"
Then the transform-prompt placeholder is pushed on the Transform back stack; when I press back I return
to Transform.

### Scenario 5: Back follows "exit through home"

Given the app is on the Transform or Ask AI root screen
When I press system back
Then the app shows the Notes root screen instead of exiting.
Given the app is on the Notes root screen with no nested entry
When I press system back
Then the app exits normally.

### Scenario 6: Navigation state survives configuration changes

Given I am on Ask AI after visiting Transform
When the device rotates
Then the same destination is shown and the Notes/Transform back stacks are unchanged.

### Scenario 7: Shell is screenshot-covered

Given the screenshot suite runs
When it renders the empty shell and each top-level screen
Then reference images exist for the shell in light and dark, Transform, Ask AI and Settings, and the
comparison task passes.

## Repository Research

### Files Inspected

- `AGENTS.md` - skill-loading rule, verification surfaces, definition of done.
- `PROGRESS.md` - `bootstrap-android-project` accepted; next feature is this one; emulator `Thoughts_Test` used for instrumented runs.
- `feature_list.json` - feature metadata; verification requires navigation, back, and screenshot coverage; notes say "three primary destinations plus Settings; editor and transform prompt are nested screens".
- `DESIGN.md` - Layout ("three destinations only: Notes, Transform, Ask AI"), components (top app bar, empty state), Settings sections, accessibility baseline, phone-first responsive baseline.
- `CONTEXT.md` - `Note`, `Ask AI`, `Library`, `Notes-Only Mode` terminology to reuse in copy.
- `ARCHITECTURE.md` - package boundaries (`ui/`, `feature/`, `domain/`, `data/`, `ai/`), dependency direction, build constraints, verification surfaces.
- `docs/technical-discovery.md` - Navigation 3 adopted at bootstrap; phone-first MVP; Compose tests and screenshot tests expected.
- `docs/risks-and-open-questions.md` - still lists "Navigation Compose versus Navigation 3" and "Screenshot testing tool" as open implementation questions; this feature resolves both.
- `docs/specs/bootstrap-android-project.md` - accepted spec, as-built deviations, screenshot tests explicitly deferred to a later feature.
- `app/src/main/kotlin/com/thoughts/app/NavigationKeys.kt` - one `@Serializable data object Main : NavKey`.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - `rememberNavBackStack(Main)` + `NavDisplay` + `entryProvider { entry<Main> ... }`.
- `app/src/main/kotlin/com/thoughts/app/MainActivity.kt` - `@AndroidEntryPoint`, `enableEdgeToEdge()`, `ThoughtsTheme { MainNavigation() }`.
- `app/src/main/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreen.kt` - the screen this feature replaces.
- `app/src/main/kotlin/com/thoughts/app/ui/theme/{Theme,Color,Type,Shape}.kt` - light/dark schemes and tokens already implement `DESIGN.md`; dynamic color intentionally off.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - only `app_name` and three placeholder strings exist; all new copy needs both locales.
- `app/src/androidTest/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreenTest.kt` - instrumented Compose test using `androidx.compose.ui.test.junit4.v2.createComposeRule` and resolving copy from resources.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties` - Navigation 3 `1.0.1`, `lifecycle-viewmodel-navigation3 2.11.0`, Compose BOM `2026.09.00`, AGP `9.5.1`; no screenshot test configuration; only `testDebugUnitTest` unit tests configured.
- `init.sh` - wrapper + `gradlew --version` + `assembleDebug`; no test tasks.

### Existing Patterns To Follow

- Single `:app` module; `ui/` holds Compose screens; navigation keys and the nav host stay in the root
  `com.thoughts.app` package, as established by bootstrap.
- Material 3 only, tokens from `ui/theme`; no dynamic color, no custom fonts.
- All user-visible copy comes from string resources in `values/` and `values-es/`.
- Compose instrumented tests live in `androidTest` and resolve expected copy from resources, so they pass
  on a Spanish-locale emulator.
- `@Serializable data object`/`data class` route keys implementing `androidx.navigation3.runtime.NavKey`.
- Durable build constraints stay untouched: configuration cache off, ObjectBox kapt plugin unchanged.

### Current Gaps

- Only one destination exists; no bottom bar, no back stacks, no nested routes.
- No screenshot-test infrastructure (bootstrap deliberately deferred it).
- No `MainActivity` bottom-bar-specific inset handling and no `isNavigationBarContrastEnforced` setting.
- `Navigation 3 1.0.1` API details for multi-stack decorated entries are unverified in this repo; the
  recipe set may target a newer artifact. Must be confirmed against the resolved artifacts before use.

## Technical Approach

1. **Route keys.** In `NavigationKeys.kt`, replace `Main` with:
   `@Serializable data object Notes`, `Transform`, `AskAi` (top-level), and `Settings`, `NoteEditor`,
   `TransformPrompt` (nested). Top-level set = `Notes, Transform, AskAi`; start route = `Notes`.
2. **Navigation state.** Follow the Nav3 *multiple back stacks* recipe: a `rememberAppNavigationState`
   composable that keeps one `rememberNavBackStack(key)` per top-level route plus a `MutableState` for
   the selected top-level route, and an `AppNavigator` with `switchTo(key)`, `push(key)`, `goBack()`.
   Entries are produced with `rememberDecoratedNavEntries` decorated by
   `rememberSaveableStateHolderNavEntryDecorator()` and `rememberViewModelStoreNavEntryDecorator()` so
   per-destination state survives tab switches, rotation and process death. Visible entries are the
   start route plus the selected route ("exit through home"): back on a non-start root selects Notes,
   back on a nested entry pops it, back on the Notes root does nothing so the system exits the app.
3. **Shell UI.** `MainNavigation()` becomes `ThoughtsApp()`: a root `Scaffold` with
   `contentWindowInsets = WindowInsets(0.dp)` and `bottomBar = AppBottomBar(...)`, whose content is a
   `NavDisplay(entries = ..., onBack = navigator::goBack)` padded and inset-consumed with the root
   `PaddingValues`. Each screen owns its own `Scaffold` + `TopAppBar`, so the status bar inset is
   handled by the top app bar and the navigation-bar inset by the bottom bar - do not wrap the root in
   `safeDrawingPadding()` or add a second bottom inset.
4. **Screens (placeholders only).** `NotesScreen` uses a `LargeTopAppBar` with
   `exitUntilCollapsedScrollBehavior` and a `LazyColumn` containing the static empty state, a "New
   note" FAB (`onCreateNote`) and a Settings icon action (`onOpenSettings`). `TransformScreen` shows a
   title, a static explanation and a "Continue" action. `AskAiScreen` shows a title, static
   explanation and an "On-device" note. `SettingsScreen` shows a title, a static placeholder list of the
   sections from `DESIGN.md` and a back action. `NoteEditorPlaceholderScreen` and
   `TransformPromptPlaceholderScreen` show a title plus a short "arrives in a later feature" body and a
   back action. No counts, dates, or fake data anywhere (`DESIGN.md` "Don't show fake metrics").
5. **Bottom bar.** Material 3 `NavigationBar` + `NavigationBarItem`, three items in the fixed order
   Notes, Transform, Ask AI. Labels from string resources; each icon has `contentDescription = null`
   because the label already supplies the accessible name. Icons come from
   `androidx.compose.material.icons.Icons` only if `material-icons-core` is on the resolved
   `debugCompileClasspath` (verify with `./gradlew :app:dependencies`); otherwise add
   `material-icons-core` explicitly to the catalog. Do not add `material-icons-extended` for a single
   glyph - prefer a core icon or a small vector drawable resource, and record the choice. Each screen root exposes a stable `Modifier.testTag` (`notes_screen`,
   `transform_screen`, `ask_ai_screen`, `settings_screen`, `note_editor_screen`,
   `transform_prompt_screen`) because titles duplicate bottom-bar labels.
6. **Activity.** Keep `enableEdgeToEdge()`, keep `android:windowSoftInputMode="adjustResize"` on
   `MainActivity`, and set `window.isNavigationBarContrastEnforced = false` before `setContent` so the
   bottom bar colour draws to the screen edge on API 29+.
7. **State restoration.** Do not add `android:configChanges` or `android:screenOrientation`. Any
   interactive placeholder state (for example the Transform preset chip selection) uses
   `rememberSaveable`; lazy-list and scroll state use `rememberLazyListState` / `rememberScrollState`.
8. **Copy.** Move every visible string to `values/strings.xml` and `values-es/strings.xml`; delete the
   three `placeholder_*` strings and the `ui/placeholder` package. Spanish must be a real translation,
   not English reuse.
9. **Screenshot testing.** Configure the Compose Preview Screenshot Testing tool through an AGP test
   suite in `app/build.gradle.kts`:
   `testOptions { screenshotTests.create("screenshotTest") { engineVersion = ...; targetVariants.add("debug"); dependencies { implementation(libs.androidx.compose.ui.tooling); implementation("com.android.tools.screenshot:screenshot-validation-api:...") } } }`,
   with `android.experimental.enableScreenshotTest=true` and
   `android.experimental.testSuiteSupport=true` in `gradle.properties`.
   Put `@PreviewTest` + `@Preview` composables in `app/src/screenshotTest/kotlin/...`: the empty shell
   (`Scaffold(bottomBar = AppBottomBar(Notes)) { NotesScreen(...) }` composed from production
   composables), plus Transform, Ask AI and Settings. Generate references with the `update...` task,
   then verify with the `test...` task. Confirm the exact engine version, task names and reference
   directory with `./gradlew :app:tasks --all` before pinning them in the catalog.
10. **Sanctioned fallback.** If the AGP screenshot test suite cannot resolve or run on AGP `9.5.1`
    after a genuine attempt, do not silently drop screenshot coverage: switch to a Dropshots
    instrumented screenshot test for the same five screens, commit the references, and record the
    blocker and decision in *Implementation Notes*. Anything else (for example a hand-made preview
    screenshot committed by hand) does not satisfy the feature's verification.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/NavigationKeys.kt` - modify; six route keys replace `Main`.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - modify; app shell, navigation state, navigator, entry provider.
- `app/src/main/kotlin/com/thoughts/app/MainActivity.kt` - modify; host `ThoughtsApp()`, disable nav-bar contrast enforcement.
- `app/src/main/kotlin/com/thoughts/app/ui/shell/AppBottomBar.kt` - create; three-item `NavigationBar`.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt` - create; empty state, FAB, Settings action, large top app bar.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteEditorPlaceholderScreen.kt` - create; nested placeholder with back action.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformScreen.kt` - create; placeholder with "Continue".
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformPromptPlaceholderScreen.kt` - create; nested placeholder with back action.
- `app/src/main/kotlin/com/thoughts/app/ui/askai/AskAiScreen.kt` - create; placeholder.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/SettingsScreen.kt` - create; placeholder with back action.
- `app/src/main/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreen.kt` - delete; replaced by `NotesScreen`.
- `app/src/main/res/values/strings.xml`, `app/src/main/res/values-es/strings.xml` - modify; add shell copy, remove `placeholder_*`.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - create; navigation/back behavior test.
- `app/src/androidTest/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreenTest.kt` - delete; superseded.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` - create; preview-based screenshot tests.
- `app/src/screenshotTestDefaultDebug/reference/` - generated; committed reference images (confirm final path from the update task).
- `app/build.gradle.kts` - modify; screenshot test suite DSL.
- `gradle.properties` - modify; screenshot/test-suite experimental flags.
- `gradle/libs.versions.toml` - modify; screenshot engine/validation API versions (and icons only if truly needed).
- `ARCHITECTURE.md` - modify; navigation shell structure, route ownership, screenshot test surface.
- `AGENTS.md` - modify; add the screenshot test command to *Build And Verification*.
- `docs/technical-discovery.md` - modify; record Navigation 3 multi-stack + screenshot tool decisions.
- `docs/risks-and-open-questions.md` - modify; resolve the Navigation and screenshot-tool open questions.
- `PROGRESS.md`, `feature_list.json` - modify; status and evidence.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` (Layout, Top App Bar and Search, Empty and Error States, Settings, Accessibility Baseline).
- Screens or states affected: Notes (empty library), Transform placeholder, Ask AI placeholder, Settings placeholder, editor placeholder, transform-prompt placeholder, bottom navigation (selected/unselected), light and dark themes.
- New design artifact required: no - `DESIGN.md` already defines the three-destination bottom bar, the empty state, the top app bar behavior and the Settings sections. Placeholder screens must use the existing tokens and must not invent new colors, AI accents, metrics, or cloud/sync affordances.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - the shell establishes navigation structure, per-destination back stacks, route-key ownership and a new verification surface (screenshot suite). Package boundaries (`ui/`) stay as documented.
- `CONSTRAINTS.md`: not needed - no new durable MUST beyond what `DESIGN.md` (three destinations) and `AGENTS.md` (verification) already say; do not create a second rules file.
- `AGENTS.md`: update - *Build And Verification* gains the screenshot test command and the fact that navigation behavior is covered by `connectedDebugAndroidTest`.
- Other docs: `docs/technical-discovery.md` (Navigation 3 multi-stack pattern + screenshot testing decision), `docs/risks-and-open-questions.md` (close the two resolved open questions), `PROGRESS.md`, `feature_list.json`.

## Risks And Mitigations

- **Navigation 3 API drift.** `rememberDecoratedNavEntries`, `rememberSaveableStateHolderNavEntryDecorator`
  and the `NavDisplay(entries = ...)` overload may differ in `1.0.1`. Verify by compiling a minimal
  `ThoughtsApp` first; if an API is missing, use the `basic`/`basicdsl` recipe with one
  `rememberNavBackStack` per destination and an explicit `SaveableStateHolder`, and record the deviation.
- **Experimental screenshot suite.** The AGP test-suite screenshot API is experimental. Pin the engine
  and validation API versions in the catalog, confirm task names from `./gradlew :app:tasks --all`, and
  use the sanctioned Dropshots fallback only after a real failure, with the reason recorded.
- **Insets double-counting.** A root `Scaffold` plus per-screen `Scaffold`s can double-apply the status
  bar or navigation-bar inset. Prove the contract with the light/dark screenshots and a 320 dp check.
- **Icon availability.** `material-icons-core` may not be on the resolved classpath. Verify it first;
  adding an icons artifact or `material-icons-extended` for one glyph inflates the APK and needs a
  recorded justification.
- **Test-host back dispatch.** Asserting system back from the Compose test host depends on `NavDisplay`
  registering its `NavigationEvent` handler correctly. If `Espresso.pressBack()` cannot exercise it
  reliably, keep the in-app back assertions in the test and cover system back with a manual ADB check,
  recording the deviation.

## Implementation Plan

1. Load `navigation-3`, `edge-to-edge` and `testing-setup`; run `./init.sh` and confirm the baseline is green.
2. Confirm the Navigation 3 `1.0.1` API surface used by the multi-back-stack recipe (decorated entries, `NavDisplay(entries = ...)`) against the resolved artifacts; if it differs, adapt the recipe and record the deviation.
3. Implement route keys, navigation state, navigator, `AppBottomBar` and `ThoughtsApp`; wire `MainActivity`.
4. Implement the six placeholder screens and all English/Spanish copy; delete the old placeholder package and test.
5. Add `AppNavigationTest` and make it pass on the emulator, including the "exit through home" back check.
6. Configure the screenshot test suite, write the previews, generate references, and make the comparison task pass.
7. Verify insets, dark theme, Spanish locale, rotation and 320 dp width manually; capture screenshots.
8. Update `ARCHITECTURE.md`, `AGENTS.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, `feature_list.json`.

## Implementation Tasks

- [x] Run `./init.sh` and record the green baseline before editing.
- [x] Verify the Navigation 3 `1.0.1` APIs required by the multiple-back-stacks recipe.
- [x] Replace `Main` with the six route keys and implement `rememberAppNavigationState` + `AppNavigator` with "exit through home" back behavior.
- [x] Implement `AppBottomBar` (three items, labels from resources, `contentDescription = null` icons) and `ThoughtsApp` with the root `Scaffold`/`NavDisplay` inset contract.
- [x] Implement `NotesScreen` empty state (large top app bar, empty-state copy, "New note" FAB, Settings action) with a screen `testTag`.
- [x] Implement the Transform, Ask AI, Settings, editor and transform-prompt placeholders with back actions and `testTag`s.
- [x] Add all new strings to `values/` and `values-es/`; remove `placeholder_*` and the old placeholder package/test.
- [x] Set `window.isNavigationBarContrastEnforced = false` in `MainActivity`; keep `enableEdgeToEdge()`.
- [x] Write `AppNavigationTest` covering initial state, all three tabs, Settings push/pop, FAB push/pop, Continue push/pop and back-from-tab returning to Notes.
- [x] Configure the AGP screenshot test suite and flags; write previews for the empty shell (light and dark), Transform, Ask AI and Settings.
- [x] Generate reference images and make the screenshot comparison task pass.
- [x] Manually verify dark theme, Spanish locale, rotation/state retention, system back gesture and 320 dp width; capture artifacts under `docs/artifacts/app-navigation-shell/`.
- [x] Update the durable docs, `PROGRESS.md` and `feature_list.json` with evidence.

## Verification Plan

- `./init.sh` exits `0` (unchanged: `gradlew --version` + `assembleDebug`, no long-running process).
- `./gradlew :app:assembleDebug` exits `0`.
- `./gradlew :app:testDebugUnitTest` exits `0` (the existing `ThoughtsShapesTest`; no new unit-testable logic is expected).
- `./gradlew :app:connectedDebugAndroidTest` on a running emulator (for example `Thoughts_Test`) reports `AppNavigationTest` with 0 failures. It asserts: Notes is the start destination; each bottom-bar item shows its screen; Settings pushes from Notes and back returns; "New note" pushes the editor placeholder and back returns; "Continue" pushes the transform-prompt placeholder and back returns; system back from the Transform root shows Notes.
- `./gradlew updateScreenshotTestDefaultDebugTestSuite` then `./gradlew testScreenshotTestDefaultDebugTestSuite` (confirm exact task names with `./gradlew :app:tasks --all`; on Windows without an executable bit use `bash ./gradlew ...`) exits `0`, and the reference images are committed.
- `./gradlew :app:lintDebug` exits `0` with no new errors (existing known warnings may remain).
- Manual on the emulator: launch, switch tabs, press system back from Transform and Ask AI, open Settings and the two nested placeholders, rotate, switch to Spanish, set width to 320 dp and font scale 1.3x. Nothing overlaps the status/navigation bars and nothing is clipped.
- No persistent E2E harness exists in this repository (no UI Automator/Appium setup, and `init.sh` must stay non-blocking). The user-visible navigation flow is therefore covered by the instrumented Compose navigation test plus the screenshot suite, which is the strongest available coverage for this slice; state that explicitly in `PROGRESS.md` rather than adding a new E2E framework.

## Evidence To Capture

- `assembleDebug`, `testDebugUnitTest`, `connectedDebugAndroidTest` and `lintDebug` result lines.
- `AppNavigationTest` result counts (`tests=` / `failures=`) and the test names that cover tabs, Settings, FAB, Continue and back.
- Screenshot comparison task output plus the committed reference directory path.
- Screenshots at `docs/artifacts/app-navigation-shell/` for: Notes empty shell (light and dark), Transform, Ask AI, Settings, Spanish locale, 320 dp width, and the rotated state.
- `./init.sh` exit status.
- `feature_list.json`: `status` -> `in_progress` while working, then `passing` (or `accepted` after independent validation) with the evidence entries above.

## Validator Checklist

- [ ] Implementer and validator loaded `.agents/skills/navigation-3/SKILL.md`, `.agents/skills/edge-to-edge/SKILL.md` and `.agents/skills/testing-setup/SKILL.md`.
- [ ] Implementation stays inside this feature's scope: no domain, data, AI, ViewModel, repository, or real editor/transform behavior.
- [ ] Exactly three bottom-bar destinations (Notes, Transform, Ask AI); Settings is nested and never appears in the bottom bar.
- [ ] All seven acceptance scenarios pass, including back-from-tab returning to Notes and back-from-Notes-root exiting.
- [ ] Navigation state survives rotation and tab switching; no `android:configChanges` or `screenOrientation` was added.
- [ ] English and Spanish copy exist for every new string and the Spanish strings are translated.
- [ ] No new permission, network call, backup change, or telemetry dependency was introduced.
- [ ] Screenshot suite exists, references are committed, and the comparison task passes (or the sanctioned Dropshots fallback is documented in *Implementation Notes* with the blocker).
- [ ] Verification evidence is recorded in `PROGRESS.md` and `feature_list.json`.
- [ ] `ARCHITECTURE.md`, `AGENTS.md`, `docs/technical-discovery.md` and `docs/risks-and-open-questions.md` reflect the new navigation shell and test commands.
- [ ] `./init.sh` still runs green from a clean checkout and starts no long-running process.

## Implementation Notes (append while implementing)

- Navigation 3 API deviations: the `1.0.1` artifacts provide
  `rememberDecoratedNavEntries(backStack, entryDecorators, entryProvider)` (parameter names differ
  from the recipe's `entries(...)` wording), `rememberSaveableStateHolderNavEntryDecorator()` and
  `rememberViewModelStoreNavEntryDecorator()` as required. `rememberNavKey` does not exist in
  `1.0.1`, so the selected top-level route is persisted as a saveable **index** into the top-level
  route list (`rememberSaveable { mutableIntStateOf(...) }`) instead of storing a `NavKey`; `NavKey`
  instances are not bundle-saveable on their own. Behavior is unchanged. Volume/system back is
  dispatched by `NavDisplay(onBack = navigator::goBack)`; `Espresso.pressBack()` drives it in the
  instrumented test, so no manual-only fallback was needed for back dispatch.
- Screenshot suite task names and reference path: exact names confirmed with
  `./gradlew :app:tasks --all` are `updateDebugScreenshotTestDefaultTestSuite` and
  `testDebugScreenshotTestDefaultTestSuite` (the spec's guessed `...ScreenshotTestDefaultDebug...`
  order is wrong). References are generated at `app/src/screenshotTestDefaultDebug/reference/`.
  Engine and validation API are pinned to `0.0.1-alpha17`.
- AGP 9.5.1 caveat: Compose Preview registers a release preview task, and release unit tests are
  disabled by default, so the release variant failed with "Compose Preview requires unit tests".
  `VariantBuilder.enableUnitTest` / `unitTestEnabled` are `@Deprecated(level = HIDDEN)` in AGP 9 and
  cannot be referenced from the Kotlin DSL. The supported replacement is used in
  `app/build.gradle.kts`:
  `(variantBuilder as HasHostTestsBuilder).hostTests[HostTestBuilder.UNIT_TEST_TYPE]?.enable = true`.
- Icons and any added dependency: `material-icons-core` is not on the resolved classpath, so no
  icons artifact was added. Six small vector drawables are committed instead (`ic_notes`,
  `ic_transform`, `ic_ask_ai`, `ic_settings`, `ic_arrow_back`, `ic_add`); none is a new dependency.
  The only new build dependencies are the two screenshot-suite artifacts (`ui-tooling` and
  `screenshot-validation-api`), scoped to the screenshot test suite.
- Testability finding: `ExtendedFloatingActionButton` places its label under a
  `clearAndSetSemantics` node, so the merged semantics tree exposes no `Text` for "New note".
  The FAB now carries `Modifier.testTag("notes_new_note")` and the instrumented test asserts/clicks
  by tag. The screen roots keep the spec's `*_screen` tags.
- Manual verification results: on `Thoughts_Test` (API 37, 1080x2424, 420 dpi) the shell launches on
  Notes with the three-item bottom bar; Transform, Ask AI and Settings render without overlap; the
  back action pops Settings and both nested placeholders; system back from Transform and Ask AI shows
  Notes and back from the Notes root exits to the launcher; rotating to landscape keeps the
  transform-prompt entry and its state; Spanish locale (`cmd locale set-app-locales`) shows fully
  translated copy; at 320 dp width (840 px override) no label, FAB or content is clipped; dark theme
  uses the night palette. Artifacts are under `docs/artifacts/app-navigation-shell/`.
- Validator repair 1 (design-token compliance): `secondaryContainer`/`onSecondaryContainer` are now
  defined in both colour schemes from the DESIGN.md primary-container pair, and `AppBottomBar`
  passes explicit `NavigationBarItemDefaults.colors` (`primaryContainer` indicator,
  `onPrimaryContainer` selected icon, `primary` selected label, `onSurfaceVariant` unselected
  contents). The Ask AI "On-device" badge now uses the documented `ai-badge` pattern
  (`surfaceContainerHigh` fill, `tertiary` content) instead of the undefined
  `tertiaryContainer`/`onTertiaryContainer` roles. All five screenshot references and the device
  artifacts were regenerated; a pixel audit of the five reference PNGs found zero pixels of the
  Material baseline lavender (`#E8DEF8`/`#4A4458`) or pink (`#FFD8E4`/`#31111D`) while the emerald
  indicator (`#00855D`/`#00513A`) and the sky-cyan badge (`#E2E7FF` + `#006194`) are present.
- Validator repair 2 (1.3x font scale): bottom-bar labels are rendered single-line with
  `TextOverflow.Ellipsis`; the ellipsis affects only the visual line and the full label stays in the
  semantics tree for TalkBack. Verified English and Spanish at `wm size 840x2424` and
  `settings put system font_scale 1.3`; every label measures one 55 px line inside the 80 dp bar in
  both locales and nothing overlaps the status/navigation bars. Artifacts:
  `notes-320dp-1.3x-en.png`, `notes-320dp-1.3x-es.png`, `ask-ai-320dp-1.3x-es.png` and
  `settings-320dp-1.3x-es.png`. The emulator was restored afterwards (size reset, font scale 1.0,
  `en-US` app locale, light theme, portrait) and re-verified.
- Validator observation (non-blocking): `SettingsScreen` now feeds the scaffold insets into the
  `LazyColumn` `contentPadding` and consumes them, instead of applying them as a parent `padding`.

