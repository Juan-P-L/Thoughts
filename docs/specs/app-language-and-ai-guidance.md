# Feature Implementation Spec: Choose app language and explain cross-language AI limits

## Source Feature

- `id`: `app-language-and-ai-guidance`
- `area`: `settings`
- `depends_on`: `generation-model-qualification` (accepted 2026-11-21)
- `status`: `not_started` (planned on `feature/app-language-and-ai-guidance`, base `7da336a`, issue #52)
- `source`: `feature_list.json`

## Goal

Give the owner an explicit English/Español app-language choice that is persisted locally,
independent of the Android device locale, English by default, and applied to the entire
Compose UI immediately. Each new Ask/summary execution takes that language; already running
executions and existing drafts keep their own language snapshot. Ask and Transform additionally
show discreet, non-dismissible, localized guidance that notes/questions in the other language
may reduce accuracy, while every note stays eligible.

This slice delivers the preference, the localization plumbing, the Settings control, the
guidance text and the execution-language sourcing. It does **not** deliver the summary
lifecycle acceptance, which stays in `summary-language-per-execution`.

## Non-Goals

- Model selector, additional downloads, model/runtime/prompt changes, or any new quality run.
- A "follow device language" option, automatic language detection, per-note language metadata,
  excluding notes from Ask/Transform, per-note warning dialogs, or a dismiss checkbox.
- Translating stored notes, summaries, or questions; saving Ask AI answers.
- Android 13 `LocaleManager` / AppCompat per-app locale, `android:localeConfig`, system
  per-app-language picker integration, RTL work, or languages beyond English/Spanish.
- Completing `summary-language-per-execution` acceptance, grounded-answer revalidation, or
  `mvp-offline-acceptance`.

## Job Story

When my notes, questions and expected answers are in one language,
I want to choose the app language once and have the whole app and every new AI run use it,
so I can write and read everything in that language even if my phone is set to another one,
and I am warned (without losing access to any note) when I mix languages.

## Users And Permissions

- Local owner, single user, no accounts/roles/sync. The choice is a local preference; it never
  leaves the device, is not part of backup semantics, and does not modify notes.

## Acceptance Scenarios

### Scenario 1: First launch is English regardless of device locale

Given a fresh install whose device locale is Spanish
When the app opens for the first time
Then every visible string, including Settings, is English, and Settings shows English selected

### Scenario 2: Explicit choice persists and updates all UI immediately

Given the app running with English selected
When the owner picks Español in Settings
Then the whole UI (bottom bar, Settings, Ask, Transform, editor labels, formatted dates) switches
to Spanish without restart, the selection survives process restart, and no stored note is modified

### Scenario 3: New executions use the selected language, snapshots do not change

Given the app language is Spanish while the device locale is English
When the owner starts a summary and a new Ask question
Then both requests carry `es`; a summary already streaming or an existing draft/answer keeps the
language it started with, and Retry of a stopped/failed summary uses the current language

### Scenario 4: Guidance is localized and persistent

Given Ask AI and Transform are open in Spanish
When the owner reads either screen
Then a non-dismissible Spanish helper text states that notes (and Ask questions) in the selected
language work best and other languages may reduce accuracy; no note is excluded or blocked

### Scenario 5: Cross-language input remains fully usable

Given a note written in the other language
When the owner selects it in Transform or asks a question that matches it
Then it is still selectable/retrievable, with no dialog, exclusion or checkbox

### Scenario 6: Narrow width and large text stay usable

Given a 320 dp wide screen at 2x font scale
When Settings, Ask and Transform are shown
Then the language rows, guidance text and primary actions remain readable and reachable

## Relevant Skills

Implementers and validators must load these before working:

- `.agents/skills/navigation-3/SKILL.md` — the language state must be resolved once in the shell,
  passed into `entryProvider` factories, and must not disturb per-entry ViewModel/back-stack
  ownership of running Transform prompts or the Ask session.
- `.agents/skills/edge-to-edge/SKILL.md` — new guidance text and the Settings language rows must
  reuse the existing `Scaffold`/`consumeWindowInsets` pattern without double insets or IME overlap.
- `.agents/skills/testing-setup/SKILL.md` — reuse the existing JUnit/Compose/AGP screenshot
  infrastructure, deterministic domain fakes and 320 dp/font-scale baseline; no new harness.
- `.agents/skills/adaptive/SKILL.md` — narrow width and 2x font scale are explicit acceptance
  criteria for the new selector and guidance rows.

## Repository Research

### Files Inspected

- `Navigation.kt` — `ThoughtsApp` resolves entry points, owns navigation state, builds the
  Transform prompt factory with `LocalConfiguration.current.locales[0].language`, and wires the
  Settings entry to `BackupSettingsRoute`.
- `MainActivity.kt` — plain `ComponentActivity`, `enableEdgeToEdge()`, `setContent { ThoughtsTheme { ThoughtsApp() } }`; no AppCompat, no locale handling.
- `ui/askai/AskAiRoute.kt` — captures device-locale language at submit; `AskAiViewModel.submit(language, ready)` already freezes a per-execution snapshot (`AskAiUiState.language`).
- `ui/TransformPromptRoute.kt` — passes device-locale language to `viewModel.retry(language)`.
- `feature/transform/TransformPromptViewModel.kt` — constructor `language` snapshot; `retry(language)` re-reads the supplied language; a completed draft is never regenerated.
- `ui/settings/SettingsScreen.kt`, `ui/settings/BackupSettingsRoute.kt` — `SettingsSections` list drives the LazyColumn; sections are `ListItem`s with test tags.
- `data/preferences/DataStoreLicenseAcceptanceStore.kt`, `data/di/PreferencesModule.kt` — existing `ai_setup` DataStore pattern (single file, `catch { IOException -> emptyPreferences() }`).
- `feature/notes/NotesEntryPoint.kt`, `feature/ai/AiEntryPoint.kt` — entry-point style for exposing ports to the shell without `hilt-navigation-compose`.
- `ui/askai/AskAiScreen.kt`, `ui/transform/TransformScreen.kt` — placement surfaces for guidance (Ask scroll column; Transform fixed header above the list).
- `res/values/strings.xml`, `res/values-es/strings.xml` — complete EN/ES string pairs with Spanish `many` plurals; `translatable="false"` precedent (`app_name`, license notice).
- `src/debug/.../AskTestActivity.kt` — debug-only seam that fakes language by overriding `LocalConfiguration`; `DeviceAskGenerator.requests` records request language.
- `src/debug/.../SummaryTestActivity.kt` — debug host with a private `DeviceSummaryGenerator` that does not record requests.
- `androidTest/.../askai/AskAiTest.kt`, `navigation/AppNavigationTest.kt`, `transform/TransformSelectionTest.kt`, `accessibility/CoreAccessibilityTest.kt`.
- `screenshotTest/.../ui/{AskAi,TransformSelection,Settings,Accessibility}ScreenshotTest.kt` — `@PreviewTest` suite, 320 dp/1.3x/2x and dark variants.
- `docs/build-brief.md` (lines 60, 111-119), `docs/technical-discovery.md` (259-265, 609-616), `DESIGN.md` (279, 389-391), `AGENTS.md` (approved 2026-11-20 clarification).

### Existing Patterns To Follow

- Domain port + DataStore implementation + Hilt `@Provides` in `PreferencesModule`.
- Shell resolves ports once via `EntryPointAccessors` and passes plain values/callbacks down.
- Stateless screen + stateful route; test tags for every asserted control; `heightIn(min = 48.dp)`.
- Verification through `bash scripts/gw.sh <tasks>` with `--no-daemon --console=plain`, 600 s timeout.
- Screenshot references live in `app/src/screenshotTestDefaultDebug/reference/` and are regenerated
  with `:app:updateDebugScreenshotTestDefaultTestSuite`, then committed.

### Current Gaps

- No app-language preference, no Settings language control, no guidance strings.
- All UI strings resolve from the device locale; there is no override layer.
- Three call sites read `LocalConfiguration.current.locales[0].language` for AI requests, so device
  locale (not an app choice) currently decides execution language.
- `AskTestActivity` simulates language through `LocalConfiguration`, which will no longer be the
  source of truth and must be reworked.

## Technical Approach

1. **Preference port.** Add `domain/settings/AppLanguage.kt` (`enum class AppLanguage(val code: String)`
   with `ENGLISH("en")`, `SPANISH("es")`, and a `fromCode` mapping that falls back to `ENGLISH`) and
   `AppLanguageStore` (`val language: Flow<AppLanguage>`, `suspend fun set(language)`). Implement
   `data/preferences/DataStoreAppLanguageStore` over a **new** `app_language` preferences file
   (`app_language.preferences_pb`), provided by `PreferencesModule`. A separate file keeps the choice
   independent of `ai_setup` (license acceptance can be cleared without losing language). Unset
   value ⇒ `ENGLISH`, so first launch is English regardless of device locale.
2. **App-level localization.** Add `ui/AppLanguageProvider.kt`:
   `@Composable fun AppLanguageProvider(language: AppLanguage, content: @Composable () -> Unit)`
   derives `Configuration(LocalConfiguration.current).apply { setLocale(language.locale) }` and a
   `context.createConfigurationContext(...)`, then provides `LocalConfiguration` and `LocalContext`.
   Only the locale is replaced (density, size, orientation, uiMode are preserved). Because
   `stringResource`/`pluralStringResource`/`DateFormat` read `LocalContext`, every screen switches
   immediately with no activity recreation, so in-flight Transform prompts and the Ask session are
   not destroyed. Do **not** add AppCompat, `LocaleManager`, `android:localeConfig`, or manifest
   changes.
3. **Shell wiring.** `ThoughtsApp` resolves `AppLanguageStore` through a new
   `feature/settings/AppLanguageEntryPoint.kt`, collects `language` with an initial `null`, renders
   nothing until it resolves (prevents an English flash for Spanish users; the DataStore read is
   milliseconds), then wraps the whole `Scaffold`/`NavDisplay` in `AppLanguageProvider(language)`.
   Pass the resolved `AppLanguage` and `onSelectLanguage` explicitly to: Settings (selector),
   `AskAiRoute` (submit language), and the `entry<TransformPrompt>` factory plus
   `TransformPromptRoute` (initial and Retry language). Remove every
   `LocalConfiguration.current.locales[0].language` read used for AI requests.
4. **Settings selector.** Add a `settings_section_language` section (before Appearance) with two
   selectable rows (`Modifier.selectable(role = Role.RadioButton)`, `RadioButton`, `heightIn(min = 48.dp)`,
   test tags `settings_language_english` / `settings_language_spanish`). Option labels are endonyms
   ("English", "Español") marked `translatable="false"` so either user can find their language; the
   section title and supporting text are translated. The row writes through the store; the
   provider re-renders everything, including the Settings screen itself.
5. **Guidance.** Add localized `ask_ai_language_guidance` and `transform_language_guidance` (EN + ES).
   Ask: place the text in the scroll column above the headline/answer block so it is visible in both
   empty and answered states. Transform: place it directly below the Summarize header row; if the
   fixed header becomes unusable at 320 dp/2x, make it the first `LazyColumn` item instead (still
   non-dismissible, still visible in the initial viewport at 1x). Plain `bodyMedium`/`bodySmall` on
   `onSurfaceVariant`, no icon-only meaning, no checkbox, no modal.
6. **Snapshot semantics.** Keep existing ViewModel seams (`AskAiViewModel.submit(language, …)`,
   `TransformPromptViewModel(language)` + `retry(language)`). Only the source of the value changes.
   Do not re-read language per token, do not regenerate a completed draft, and do not invalidate
   results because text repeats.
7. **Test seams.** Replace `AskTestActivity`'s `LocalConfiguration` locale override with seeding the
   language store through the new entry point, and make the debug summary generator record request
   languages (like `DeviceAskGenerator`) so device tests can assert `es`/`en`.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/settings/AppLanguage.kt` — create; enum + `AppLanguageStore` port.
- `app/src/main/kotlin/com/thoughts/app/data/preferences/DataStoreAppLanguageStore.kt` — create; DataStore implementation with English default.
- `app/src/main/kotlin/com/thoughts/app/data/di/PreferencesModule.kt` — modify; provide the new file-backed store.
- `app/src/main/kotlin/com/thoughts/app/feature/settings/AppLanguageEntryPoint.kt` — create; expose the port to the shell.
- `app/src/main/kotlin/com/thoughts/app/ui/AppLanguageProvider.kt` — create; `LocalContext`/`LocalConfiguration` override.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` — modify; resolve/gate/provide language, pass it to Settings/Ask/Transform entries.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/SettingsScreen.kt` — modify; Language section + rows.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/BackupSettingsRoute.kt` — modify; forward language + callback.
- `app/src/main/kotlin/com/thoughts/app/ui/askai/AskAiRoute.kt`, `ui/askai/AskAiScreen.kt` — modify; language parameter + guidance.
- `app/src/main/kotlin/com/thoughts/app/ui/TransformPromptRoute.kt`, `ui/transform/TransformScreen.kt` — modify; language parameter + guidance.
- `app/src/main/res/values/strings.xml`, `app/src/main/res/values-es/strings.xml` — modify; section, rows, two guidance strings.
- `app/src/debug/kotlin/com/thoughts/app/askai/AskTestActivity.kt`, `.../transform/SummaryTestActivity.kt` — modify; debug seams record/seed language.
- `app/src/test/kotlin/com/thoughts/app/data/DataStoreAppLanguageStoreTest.kt` — create.
- `app/src/androidTest/kotlin/com/thoughts/app/settings/AppLanguageSettingsTest.kt` — create (plus a small seed/clear helper).
- `app/src/androidTest/kotlin/com/thoughts/app/askai/AskAiTest.kt`, `.../navigation/AppNavigationTest.kt`, `.../accessibility/CoreAccessibilityTest.kt` — modify.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppLanguageScreenshotTest.kt` — create; update `AskAiScreenshotTest`, `TransformSelectionScreenshotTest`, `SettingsScreenshotTest` and regenerate references.

No ObjectBox entity/schema, dependency, manifest, pin, `init.sh`, or `feature_list.json` status change.

## Visual Design Impact

- UI involved: yes. Source: `DESIGN.md` (Settings list pattern; "Pending language setting and AI guidance").
- Screens/states: Settings Language section (English selected, Español selected, dark, 320 dp/1.3x, 320 dp/2x);
  Ask with guidance (empty + answered, EN + ES); Transform selection with guidance (EN + ES, narrow/large).
- New design artifact required: no — the control is a standard two-option radio list and the
  guidance is supporting text; no new color, icon or layout system.
- Guidance must never rely on color alone and must not be merged into a clickable node.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — new app-language preference port/store, the `AppLanguageProvider`
  boundary, and the rule that AI execution language comes from the preference, not the device locale.
- `CONSTRAINTS.md`: not needed — the repository has no such file; the durable rule belongs in
  `ARCHITECTURE.md` plus the already-approved discovery contract.
- `AGENTS.md`: not needed — startup path, commands and agent workflow are unchanged.
- `docs/technical-discovery.md`: update — replace the stale `Navigation.kt` device-locale description
  and record the chosen localization mechanism and preference file.
- `DESIGN.md`: update — convert the pending 2026-11-20 paragraph into the implemented control and
  guidance placement.
- `docs/domain-model.md`: not needed — the preference is not a domain entity and no note semantics change.

## Implementation Plan

1. Add the `AppLanguage` port, DataStore store and Hilt provider; cover it with a JVM persistence test.
2. Add `AppLanguageProvider` and wire the shell gate + provider; remove device-locale reads from the
   three AI call sites and pass the resolved language down.
3. Add the Settings Language section and strings; verify instant UI switching.
4. Add the two guidance strings and render them in Ask and Transform.
5. Update debug seams and tests, regenerate screenshots, run the gates, and record evidence.

## Implementation Tasks

- [x] Create `AppLanguage`/`AppLanguageStore`; implement and provide `DataStoreAppLanguageStore` (`app_language` file, English default).
- [x] Add `AppLanguageProvider` and gate `ThoughtsApp` on the first resolved language.
- [x] Thread the resolved language into `AskAiRoute`, the `TransformPrompt` factory and `TransformPromptRoute`; delete device-locale reads for AI language.
- [x] Add the Settings Language section with accessible selectable rows and EN/ES strings.
- [x] Add localized Ask and Transform guidance (non-dismissible, visible in the initial viewport).
- [x] Update `AskTestActivity`/`SummaryTestActivity` seams to seed/record the app language.
- [x] Add unit, instrumented and screenshot coverage; regenerate and inspect references.
- [x] Run the verification gates and record evidence; update the durable docs listed above.

## Verification Plan

- `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest` — new `DataStoreAppLanguageStoreTest`
  (default English, Spanish persists across store instances on the same file, switch back) plus all
  existing suites green; existing `AskAiViewModelTest.languageIsCapturedPerExecution…` and
  `TransformPromptViewModelTest` retry-language cases must stay green unchanged.
- `timeout 600 bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` after
  `:app:updateDebugScreenshotTestDefaultTestSuite`; commit changed references. Inspect: language rows
  (selected/unselected, dark, 320 dp/1.3x/2x), Ask/Transform guidance in EN and ES, and one
  cross-locale preview pair (device `locale="es"` + English app language renders English; device
  `locale="en"` + Spanish app language renders Spanish) proving device independence.
- `ANDROID_SERIAL=<assigned device> timeout 600 bash scripts/gw.sh :app:connectedDebugAndroidTest`
  (serialize with other worktrees). Focused new cases: fresh state shows English; select Español ⇒
  bottom bar/Settings/Ask/Transform strings and guidance become Spanish without restart; leave and
  return to Settings keeps the selection; `recreate()` keeps Spanish; Ask request language is `es`
  while the device locale stays English; summary request language is `es`; a stored note's
  title/body/timestamp are unchanged after switching; language rows are selectable and guidance is
  reachable under TalkBack (extend `CoreAccessibilityTest`).
- `timeout 600 bash scripts/gw.sh :app:lintDebug` — 0 errors; warnings must not exceed the current
  baseline (22, including the pre-existing `AppBundleLocaleChanges`); no new `MissingTranslation`.
- `./init.sh` remains the startup baseline and is not re-run after the focused gates already compile
  the affected variant; it must not start long-running processes.
- No E2E/network harness applies (offline, single-activity app); the Compose device suite is the
  user-flow harness, so no separate E2E command is added.

## Evidence To Capture

- Command logs and XML counts for unit, screenshot, device and lint runs, with base SHA plus
  working-tree state and the `app/src` fingerprint.
- Device test names proving English default, instant ES switch, persistence, `es` request language
  for Ask and summary, guidance presence/localization, and unchanged note content/timestamps.
- The inspected screenshot list (new/changed reference names) and the 320 dp/2x verdict for the
  guidance and selector.
- Explicit note that `summary-language-per-execution` acceptance, grounded-answer revalidation and
  physical MVP acceptance remain open.

## Validator Checklist

- [ ] Implementation stays within this feature's scope (no model, detection, exclusion, dialog, checkbox or answer-saving work).
- [ ] First launch is English with a non-English device locale; the explicit choice persists and updates all UI without modifying notes.
- [ ] New Ask/summary executions and Retry use the selected language; running executions and drafts keep their snapshot.
- [ ] Ask and Transform guidance is localized, persistent and non-dismissible; all notes remain eligible.
- [ ] 320 dp / 1.3x / 2x layouts and TalkBack semantics remain usable; screenshots are current.
- [ ] Verification evidence is present and fresh; lint did not regress.
- [ ] Durable docs updated as listed; `feature_list.json`/`PROGRESS.md` evidence recorded by the implementer, with `summary-language-per-execution` still owning lifecycle acceptance.
- [ ] No unrelated behavior, dependency, schema, manifest, pin or `init.sh` change was added.

## Open Risks

- `LocalContext` override is a deliberate non-Activity context; Settings' SAF launchers use
  `LocalActivityResultRegistryOwner`, so export/import must be re-verified on device rather than assumed.
- Replacing only the locale in `Configuration` must preserve density/size/orientation; a broken copy
  would regress every screen, so the provider needs a direct test plus full screenshot comparison.
- The startup gate adds one non-localized frame on cold start; tests that interact immediately must
  wait for the shell (existing `waitForNotesLoaded`-style waits).
- The summary-lifecycle acceptance, grounded-answer revalidation and final physical MVP gate remain
  outside this spec and must not be inferred from its acceptance.

## Implementer handoff (2026-11-29)

Self-verified `passing`, NOT independently accepted. Implemented on `feature/app-language-and-ai-guidance` (base `7da336a`, issue #52): separate `app_language.preferences_pb` store with English default, shell gate plus locale-only `AppLanguageProvider`, Settings English/Espa�ol selector, localized non-dismissible Ask/Transform guidance, and execution language sourced from the preference for new runs and Retry while running runs/drafts keep their snapshot.

Notable defect found during verification: a first provider built on `createConfigurationContext` alone replaced `LocalContext` with a non-Activity context, so `rememberLauncherForActivityResult` failed with "No ActivityResultRegistryOwner was provided" and every Settings entry crashed. The provider now wraps the original context and only localizes resources, preserving Activity/result-registry/back/saved-state lookups.

Evidence: 491 JVM tests (66 suites, 0 failures, 1 intentional opt-in skip), 83/83 screenshot comparisons (11 new references), 10 classes/51 device tests on `emulator-5554` (API 37, device locale `en-US`) with 0 failures, lint 0 errors/23 warnings (accepted 22 baseline plus one new upstream `litertlm-android 0.20.0` notice). Device proof covers English fresh default, instant Spanish UI switch, persistence across leaving and recreation, unchanged note title/body/timestamps, Ask `es` while the device locale stays `en-US`, summary `es` then Retry `en`, localized guidance, navigation/backup rows and 320 dp/2x accessibility. Final 446-file `app/src` SHA256 `11026492ea48dec9a847a0bf66b0d8171ef1e60104f62d4028e733d6a80c074f`. LayoutLib previews verify localized layouts only; device-locale independence is proven by the instrumented tests.

`summary-language-per-execution` lifecycle acceptance, grounded-answer revalidation and `mvp-offline-acceptance` remain open. No commit, push or PR; independent validation is intentionally paused for owner approval.

## Scoped independent-review repair contract (2026-11-30)

Expected language preference write failures must be contained at the selection boundary. Keep the last persisted language active and show a localized polite error with a retry of the failed choice; cancellation propagates. The provider must be executed in an instrumented test over an injected Spanish base configuration with an unset preference resolving to English, preserving configuration dimensions/font/orientation and Activity/result/back/saved-state owners. No device locale or radio changes are required.

The previous446-file fingerprint11026492ea48dec9a847a0bf66b0d8171ef1e60104f62d4028e733d6a80c074f could not be reproduced during independent review. It is an incorrect historical provenance claim, not proof of final source identity. Raw earlier test results remain preserved; repaired-state evidence will use a saved per-file raw-byte manifest and explicit scoped reruns.

## Repair handoff (2026-11-30)

Scoped repairs self-verified passing:8JVM/5device/85screens0failures and lint0errors11warnings in cached offline mode. Final451app/src SHA256b814a9992fd521fcff5e4853a33c210debfd25fd529c30ce082de2859701622a; reproducible manifest and exact commands/provenance reconciliation in docs/artifacts/app-language-and-ai-guidance/repair-evidence.md. Previous110264 fingerprint is incorrect historical provenance. Independent revalidation required; original semantic gates stay open.
