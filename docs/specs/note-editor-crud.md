# Feature Implementation Spec: Create and edit Markdown notes

## Source Feature

- `id`: `note-editor-crud`
- `area`: `notes`
- `depends_on`: `app-navigation-shell` (`accepted`), `objectbox-domain-storage` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 5* (unit tests for ViewModels and pure helpers), *Step 8* (screen-level screenshot tests), *Step 9* (Compose UI behavior tests, including state restoration), *Step 10* (navigation/back checks) and *Step 11* (font-scale/window variations). Deviation: this repo uses ObjectBox JVM tests, not an in-memory SQLite/Room database. Keep the existing `ObjectBoxTestBase` pattern for repository tests.
- `.agents/skills/navigation-3/SKILL.md` - required for the typed `NoteEditor(noteId)` route, `entry<T> { key -> ... }`, and per-entry ViewModel scoping. Read `references/android/guide/navigation/navigation-3/recipes/passingarguments.md` (the **basic custom `ViewModelProvider.Factory`** variant), `multiple-backstacks.md` (the existing shell contract) and `common-ui.md`.
- `.agents/skills/edge-to-edge/SKILL.md` - required for the editor's full-screen `Scaffold`, IME insets, the bottom formatting toolbar and the correct `adjustResize`/`imePadding` behavior. Apply its single-inset rule; do not double-pad the editor.
- `.agents/skills/android-cli/SKILL.md` - reference only, for ADB/emulator inspection and screenshots. Do not start, wipe, or reconfigure `emulator-5554`.

Evaluated and not selected:

- Hilt-assisted ViewModels: `.agents/skills/navigation-3/.../passingarguments.md` also documents a Hilt assisted-injection variant. This slice uses the **basic factory** variant plus a Hilt `@EntryPoint`, so no new Hilt/Compose navigation dependency is added.
- Any Markdown/editor skill: none exists under `.agents/skills/`. The Markdown scope is deliberately minimal and in-house; do not add a Markdown library. There is also no ObjectBox-specific skill; follow the accepted `docs/specs/objectbox-domain-storage.md` patterns.

## Goal

Replace the Notes placeholders with the first real notes workflow. A user can create a note, edit its title and Markdown body, and have edits autosave after a short debounce. The Notes destination lists active notes ordered by last update, opens the editor for an existing note, and supports delete with a five-second undo window before the note is permanently purged.

The feature reuses the accepted `Note`, `NoteRepository`, `NoteRepositoryImpl`, `NoteEntity` and `NoteMapper`. It adds only the observation and expired-delete cleanup the UI needs; it does not change the ObjectBox schema, add a second persistence path, or implement tags, search, indexing/embedding work, or AI.

## Non-Goals

- No tags UI or tag filtering (`tag-management-and-filtering`).
- No search (`home-search`), AI actions, Ask AI, transform, model setup, or AI readiness.
- No cloud, accounts, sync, telemetry, images, voice, audio, folders, or attachments.
- No chunking, embedding generation, WorkManager indexing, or index-state UI (`note-chunking-and-index-state`). This slice only writes the existing `indexState` marker on save.
- No rich-text WYSIWYG, block editor, version history, trash screen, or permanent-delete confirmation dialog. Delete is a soft delete with one visible undo action.
- No Markdown tables, images, HTML, strikethrough, nested lists, or editable task checkboxes in preview. Supported syntax is exactly headings, bold, italic, lists, checklists, links and code.
- No export/import, backup changes, new permissions, `INTERNET`, or new network calls.
- No new database, DAO, Room/SQLite sidecar, or ObjectBox entity change.
- No navigation redesign: exactly three bottom destinations remain; only the editor replaces the bottom bar while visible.
- No change to `init.sh` behavior; it stays non-blocking and must not start an emulator or long-running process.
- No emulator wipe, factory reset, AVD creation, `pm clear`, or display/locale/font-scale reconfiguration of `emulator-5554`.

## Job Story

When I capture a thought or revise an existing note,
I want to write a title and Markdown body and trust that my changes are saved automatically, and I want a safe undo when I delete a note,
so I can use the notes app without managing saves or worrying about accidental loss.

## Users And Permissions

- Single local app user: can create, edit, list, soft-delete, undo and purge their own notes. There are no accounts, roles, or shared resources.
- Delete is available from the Notes list only. The editor is focused on editing and back navigation.
- All data stays in the app-private ObjectBox database. Auto Backup remains disabled; no permission changes.
- Developer/agent: can run JVM tests, the Compose instrumented test on `emulator-5554`, the screenshot suite, lint and `./init.sh`.

## Acceptance Scenarios

### Scenario 1: Create a note

Given the Notes list is empty
When I tap "New note"
Then a note row is created immediately with an empty title and body, the editor opens for that note, and after I type a title and body and leave the editor the note appears in the list with the typed title and a body excerpt.

### Scenario 2: Edit and autosave

Given an existing note
When I open it, change the title and body, and stop typing for 500 ms
Then the changes are saved once, `updatedAt` advances, the status row shows Saved, and returning to the list shows the new title and excerpt with the note first in `updatedAt` order.

### Scenario 3: Save is flushed on back

Given an editor with unsaved changes younger than the 500 ms debounce
When I press the top-bar back arrow or the system back gesture
Then the pending edit is flushed before the editor pops; the note is not lost.

### Scenario 4: Notes survive an app restart

Given a saved note
When the activity is recreated/relaunched and, separately, the app process is force-stopped and started again
Then the note is still listed with the same title and body.

### Scenario 5: Delete restores with undo

Given a note in the Notes list
When I tap its delete action and then tap Undo in the snackbar
Then the note disappears while soft-deleted, `restore()` puts it back in the active list, and the snackbar closes without purging the row.

### Scenario 6: Delete expires

Given a note in the Notes list
When I delete it and do not undo within 5 seconds
Then the note is purged, its row is gone from the database, and the snackbar dismisses.

### Scenario 7: Basic Markdown only

Given the editor
When I use the bold, italic, bulleted-list, checklist and link actions, or type headings and code, then toggle preview
Then the body is stored as plain Markdown text and the preview renders headings, bold, italic, lists, checklists, links and code. There is no WYSIWYG editing, no table/image/HTML support, and no new Markdown dependency.

### Scenario 8: Empty note fallback

Given a note whose title and body are empty or whitespace
When it is shown in the list
Then the display title is "Untitled" and the excerpt says there is no text; the stored title stays empty and the note is not marked for indexing (`NOT_INDEXED`).

### Scenario 9: Editor replaces the bottom bar

Given the Notes destination
When the editor is visible
Then the three-item app bottom bar is hidden and the editor's formatting toolbar owns the IME/navigation-bar insets; closing the editor restores the app bottom bar with Notes selected.

### Scenario 10: List and empty states

Given the app is loading notes
Then a loading state is shown; when there are no active notes, the existing friendly empty state is shown with the New note FAB; when notes exist, cards show title, two-line excerpt, relative update time and a delete action.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json` - one-feature workflow, `objectbox-domain-storage` accepted, this feature's scope and three verification items.
- `CONTEXT.md`, `DESIGN.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md` - Note terminology; editor/card/empty-state design; note fields and soft-delete/undo/purge rules; in-house Markdown decision; open Markdown/undo questions.
- `ARCHITECTURE.md`, `docs/specs/app-navigation-shell.md`, `docs/specs/objectbox-domain-storage.md` - package boundaries; Nav3 back stacks/decorated entries; accepted schema, repository patterns and `ObjectBoxTestBase`.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt`, `NavigationKeys.kt`, `MainActivity.kt`, `ui/shell/AppBottomBar.kt` - typed Nav3 shell, `entry<T>` provider, edge-to-edge activity and the three-item bottom bar.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt`, `NoteEditorPlaceholderScreen.kt` - the static empty state and the placeholder this feature replaces.
- `app/src/main/kotlin/com/thoughts/app/domain/model/Note.kt`, `domain/repository/NoteRepository.kt`, `data/repository/NoteRepositoryImpl.kt`, `data/repository/ObjectBoxRepository.kt` - `Note`, existing CRUD, indexed `updatedAt`/`deletedAt`, IO/transaction helpers.
- `app/src/main/kotlin/com/thoughts/app/data/di/DatabaseModule.kt`, `RepositoryModule.kt` - singleton `BoxStore`, `@IoDispatcher`, repository bindings.
- `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt`, `NoteRepositoryTest.kt` - real-store, temporary-directory JVM test pattern.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - existing navigation test that must stay green with per-test note cleanup.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` - existing preview/reference pattern; `NotesScreen` call sites must be updated.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, `app/src/main/AndroidManifest.xml`, `init.sh` - Compose/Hilt/ObjectBox/screenshot setup, `adjustResize`, `allowBackup=false`, stripped `INTERNET`, non-blocking baseline.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - all copy is localized; add every new string in both.

### Existing Patterns To Follow

- Single `:app` module; `domain` is pure Kotlin, `data` owns ObjectBox, `ui` owns Compose, `feature` owns ViewModels/UI-state holders. `ui` never talks to ObjectBox directly.
- Repositories are `suspend`, run on `@IoDispatcher`, and use `store.callInTx` for multi-row writes. Do not add a second persistence path.
- `Note.updatedAt` and `Note.deletedAt` are indexed; `listActive()` already orders by `updatedAt` descending and excludes soft-deleted rows.
- Navigation 3: one back stack per top-level route; `rememberSaveableStateHolderNavEntryDecorator()` plus `rememberViewModelStoreNavEntryDecorator()`; `entry<T> { key -> }` receives the typed key; `NavDisplay(onBack = navigator::goBack)`.
- All user-visible strings come from `values/` and `values-es/`; new Spanish copy is a real translation.
- Tests: JUnit 4 + `kotlinx-coroutines-test` for JVM tests; Compose `createAndroidComposeRule`/`createEmptyComposeRule` for instrumented tests; Compose Preview Screenshot Testing with `updateDebugScreenshotTestDefaultTestSuite` / `testDebugScreenshotTestDefaultTestSuite`.
- Durable build constraints stay untouched: configuration cache off, ObjectBox codegen through `com.android.legacy-kapt`, `init.sh` non-blocking.

### Current Gaps

- `NotesScreen` only renders a static empty state; there is no notes list, list state, note card, delete action or snackbar.
- `NoteEditorPlaceholderScreen` is not an editor; there is no title/body field, autosave, preview, formatting toolbar or IME handling.
- `NoteRepository` has no observation surface and no expired-soft-delete cleanup; the UI feature must add the minimum needed.
- There is no `feature/` source folder or ViewModel wiring in Navigation 3; the shell removed `hilt-navigation-compose` as unused, so this feature must use the Nav3 recipe's basic `ViewModelProvider.Factory` and a Hilt entry point.
- There is no Markdown parser/renderer or formatting-insertion helper, and no drawable resources for editor actions.
- Existing `AppNavigationTest` assumes an empty library and creates data only through the placeholder; once Notes is data-backed it needs per-test cleanup and a wait for the real editor.
- No screenshot references exist for a populated notes list or the editor.

## Technical Approach

### Data flow

```
NotesRoute (stateful) -> NotesViewModel -> NoteRepository
  observeActive(): Flow<List<Note>>          (list, ordering, soft-delete exclusion)
  create(note)                               (New note FAB)
  softDelete(id, now) / restore(id)           (delete + Undo)
  purge(id)                                  (undo window expiry or snackbar dismiss)
  purgeDeletedBefore(Long.MAX_VALUE)          (finalize prior-session deletes on init)

NoteEditorRoute (stateful) -> NoteEditorViewModel -> NoteRepository
  get(noteId)                                (initial load; missing-note state)
  update(note.copy(...))                     (debounced autosave and flush)

NotesScreen / NoteCard (stateless)  <- NotesUiState
NoteEditorScreen (stateless)        <- NoteEditorUiState
MarkdownEditing + MarkdownPreview   (pure UI helpers, no repository access)
```

ViewModel construction uses the Navigation 3 recipe's **basic factory** variant because the shell intentionally removed `hilt-navigation-compose`. Add a Hilt entry point (for example `feature/notes/NotesEntryPoint.kt`) exposing `NoteRepository`; obtain it once in `Navigation.kt` with `EntryPointAccessors.fromApplication(...)`, then pass it into `NotesViewModel.Factory` and `NoteEditorViewModel.Factory`. The `rememberViewModelStoreNavEntryDecorator()` already in the shell scopes each ViewModel to its `NavEntry`, so a new `NoteEditor(noteId)` gets a fresh editor ViewModel.

Create policy: on a New note tap, call `NoteRepository.create(Note(title = "", bodyMarkdown = "", origin = USER, createdAt = now, updatedAt = now, deletedAt = null, indexState = NOT_INDEXED, aiResultId = null))` and push `NoteEditor(created.id)` only after `create` returns. This makes the route key stable across process death and avoids re-creating a row on restoration. `isCreating` disables the FAB while the create is in flight; the empty title is displayed as "Untitled" only in the list.

### State model

`NotesUiState` (in `feature/notes/NotesUiState.kt`):

- `notes: List<Note>` - active notes from `observeActive()`.
- `isLoading: Boolean` - true until the first emission.
- `isCreating: Boolean` - prevents double-tap note creation.
- `pendingDelete: PendingDelete?` - `PendingDelete(noteId: Long, displayTitle: String)` while the undo window is open.

`NoteEditorUiState` (in `feature/notes/NoteEditorUiState.kt`):

- `noteId: Long`, `isLoading: Boolean`, `isMissing: Boolean`.
- `title: TextFieldValue`, `body: TextFieldValue` - keeping `TextFieldValue` preserves cursor/selection for the formatting toolbar.
- `isPreview: Boolean`.
- `saveStatus: SaveStatus` - `IDLE`, `UNSAVED`, `SAVING`, `SAVED`, `ERROR`.
- `lastSavedAt: Long?`.

The notes list renders only `Note` domain data; "Untitled" and "No text yet" are display fallbacks in `NoteCard`, never stored values.

### Autosave debounce policy

- `AUTOSAVE_DEBOUNCE_MS = 500L` in `NoteEditorViewModel.Companion`.
- Every title/body change updates local state, marks `UNSAVED`, cancels the previous debounce job and schedules a new one.
- After 500 ms of inactivity, the ViewModel saves once. Saves are single-flight behind a `Mutex`; edits that arrive during a save schedule another debounce, so no edit is lost.
- A save writes `title`, `bodyMarkdown`, `updatedAt = now`, and `indexState`:
  - `STALE` when the body contains non-whitespace content;
  - `NOT_INDEXED` when the body is blank (domain-model empty-note rule).
- On success set `SAVED` and `lastSavedAt`; on failure set `ERROR` and keep the text in memory. No blocking dialog.
- Flush on: top-bar back, system back (a `BackHandler` in `NoteEditorRoute` calls `flushThen(onBack)`), and lifecycle `ON_STOP`. `flushThen` waits for the save before popping the editor; the ViewModel remains alive until the pop.
- Process death can lose at most the current 500 ms debounce; do not claim zero-loss autosave.

### Undo-delete policy

- `UNDO_DELETE_WINDOW_MS = 5_000L` in `NotesViewModel.Companion`.
- Delete from the list:
  1. If another delete is pending, purge that earlier note immediately.
  2. `softDelete(id, now)`; the active flow excludes the row.
  3. Set `pendingDelete` and show an **indefinite** snackbar with "Undo". The ViewModel, not the snackbar, owns the 5-second timer.
  4. After 5 seconds with no undo: `purge(id)`, clear `pendingDelete` and dismiss the snackbar.
- Undo: cancel the timer, `restore(id)`, clear `pendingDelete`; the note reappears in the active list.
- If the user dismisses the snackbar: commit immediately (`purge`).
- At `NotesViewModel` init, call `purgeDeletedBefore(Long.MAX_VALUE)` to finalize any soft-deleted row left by a previous process. A live undo window keeps the same ViewModel alive (the ViewModelStore decorator), so any soft-deleted row seen at init belongs to a dead session. The undo window itself is session-scoped; do not promise undo after a process restart.
- One pending delete at a time; the snackbar shows the latest deleted note. No trash screen.

### Markdown scope

- The body is the authoritative plain Markdown string. No WYSIWYG and no rich-text model.
- Supported syntax in the preview: ATX headings `#` through `######`; bold `**text**`/`__text__`; italic `*text*`/`_text_`; unordered lists `- ` or `* `; ordered lists `1. `; checklists `- [ ] ` and `- [x] ` (read-only glyphs); links `[label](url)` rendered as styled text (no navigation); inline code `` `code` ``; fenced code blocks ```` ``` ````.
- Formatting toolbar: bold, italic, bulleted list, checklist, link, plus a preview/edit toggle. Headings and code are typed directly; they are supported by the renderer and do not need toolbar buttons.
- `MarkdownEditing.apply(value, format): TextFieldValue` wraps the selection or prefixes the current line. `MarkdownParser`/`MarkdownPreview` are a small in-house parser and Compose renderer; no new library.
- Explicit limitations: no nested lists beyond one level, no tables, images, HTML, strikethrough, or interactive checkboxes; preview is read-only.

### Navigation and shell changes

- `NavigationKeys.kt`: change `NoteEditor` from `data object` to `@Serializable data class NoteEditor(val noteId: Long)`.
- `Navigation.kt`: `entry<Notes> { ... }` creates `NotesViewModel`; `entry<NoteEditor> { key -> ... }` creates `NoteEditorViewModel` with `key.noteId`; the FAB creates the note first and then pushes `NoteEditor(created.id)`.
- Expose `AppNavigationState.currentRoute` (last entry of the selected back stack) and hide `AppBottomBar` while `currentRoute is NoteEditor`; restore it on back. Settings still keeps the bottom bar.
- `NotesScreen` and `NoteEditorScreen` stay stateless so screenshot previews and Compose tests can render them with fixed state. `NotesRoute`/`NoteEditorRoute` are the thin stateful wrappers.

### Compose UI test and screenshot plan

- **Instrumented test:** `NoteEditorCrudTest` uses `createEmptyComposeRule()` plus `ActivityScenario.launch(MainActivity::class.java)` so it can close and relaunch the activity within one test. If the empty rule cannot see a relaunched activity on this Compose version, fall back to `createAndroidComposeRule<MainActivity>()` + `scenario.recreate()` for the automated path and keep the ADB force-stop check as the process-restart proof.
- **Test methods:**
  - `createsAndEditsNote`: tap the FAB, wait for the editor, type a title and Markdown body, wait for `Saved`, press back, assert the card; reopen, change the text, back, assert the updated excerpt.
  - `noteSurvivesActivityRelaunch`: create/save a note, close the scenario, launch a new `MainActivity`, assert the title is listed.
  - `deleteUndoRestoresAndExpiryPurges`: delete, assert the card disappears and the snackbar shows; tap Undo and assert the card returns; delete again, wait past 5 s and assert `NoteRepository.get(id) == null`.
- **Cleanup:** instrumented `NotesTestEntryPoint` exposes `NoteRepository`; `@Before`/`@After` call `purgeDeletedBefore(Long.MAX_VALUE)` and purge every `listActive()` note so `AppNavigationTest` and `NoteEditorCrudTest` never share data.
- **Stable test tags:** `notes_screen`, `notes_new_note`, `notes_empty_title`, `note_card`, `note_delete`, `note_editor_screen`, `note_editor_title`, `note_editor_body`, `note_editor_preview`, `note_editor_save_status`, `format_bold`, `format_italic`, `format_bullet`, `format_checklist`, `format_link`, `note_editor_preview_toggle`.
- **Screenshot previews:** `NotesScreenshotTest` renders the production `NotesScreen`/`NoteEditorScreen` with fixed `NotesUiState`/`NoteEditorUiState` and fixed `nowMillis`: populated list light/dark, empty list, 320x640 at 1.3x, editor light/dark with content, preview mode and a Markdown showcase (headings, bold, italic, list, checklist, link, code). Update references with `updateDebugScreenshotTestDefaultTestSuite` and verify with `testDebugScreenshotTestDefaultTestSuite`.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/repository/NoteRepository.kt` - modify; add `observeActive(): Flow<List<Note>>` and `purgeDeletedBefore(cutoffMillis: Long): Int`; keep the existing CRUD semantics.
- `app/src/main/kotlin/com/thoughts/app/data/repository/NoteRepositoryImpl.kt` - modify; implement the revision `StateFlow` observation (or an equivalent invalidation Flow) and expired-delete purge using the existing `deletedAt` index. No entity/schema change.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesUiState.kt`, `NotesViewModel.kt`, `NotesEntryPoint.kt` - create; list state, create/delete/undo/cleanup, Hilt entry point, factory.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorUiState.kt`, `NoteEditorViewModel.kt` - create; load, debounce/autosave/flush, index-state marker, factory.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt` - modify; data-backed list, loading/empty states, snackbar host, FAB, delete callback.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteCard.kt` - create; DESIGN.md note card with title/excerpt/relative time/delete action.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteEditorScreen.kt` - create; title/body fields, formatting toolbar, preview toggle, save status, word count, IME/nav-bar insets.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteEditorPlaceholderScreen.kt` - delete; replaced by the real editor.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesRoute.kt`, `NoteEditorRoute.kt` - create; stateful wrappers and back-flush handling.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/markdown/MarkdownBlocks.kt`, `MarkdownParser.kt`, `MarkdownEditing.kt`, `MarkdownPreview.kt` - create; pure block/inline parser, formatting insertion and read-only Compose renderer.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteTimestamp.kt` - create if needed; deterministic relative-time formatting with string/plural resources (avoid locale-sensitive screenshot output).
- `app/src/main/kotlin/com/thoughts/app/NavigationKeys.kt`, `Navigation.kt` - modify; route argument, ViewModel factories, bottom-bar visibility.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - modify; editor/list/delete/format/save strings and plurals, remove the placeholder body string.
- `app/src/main/res/drawable/` - create small vector drawables for delete, preview/edit, bold, italic, bulleted list, checklist and link; no icon-library dependency.
- `app/src/test/kotlin/com/thoughts/app/data/NoteRepositoryObservationTest.kt` - create; observation emissions and expired-delete purge.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/NotesViewModelTest.kt`, `NoteEditorViewModelTest.kt`, `MarkdownParserTest.kt` (and `MarkdownEditingTest.kt` if useful) - create; debounce, undo window, cleanup, Markdown blocks/format insertion.
- `app/src/androidTest/kotlin/com/thoughts/app/notes/NoteEditorCrudTest.kt`, `NotesTestEntryPoint.kt` - create; create/edit, activity relaunch, delete/undo/expiry UI coverage and per-test data cleanup.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - modify; clean the real note table before each test, wait for the data-backed list/editor, update the editor test name.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/NotesScreenshotTest.kt` - create; populated list light/dark, 320 dp/1.3x, editor light/dark, preview and Markdown showcase.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` - modify; `NotesScreen` call sites use the new stateless state.
- `app/src/screenshotTestDefaultDebug/reference/` - generated; commit the new reference images.
- `ARCHITECTURE.md` - update; observation surface, `feature/notes` ViewModels, `NoteEditor(noteId)` route, bottom-bar visibility, autosave/undo policy, Markdown renderer, test entry point.
- `docs/technical-discovery.md`, `docs/risks-and-open-questions.md` - update; record Markdown/autosave/undo decisions and any reactive-flow or process-death risk.
- `PROGRESS.md`, `feature_list.json` - update by the implementer/validator; status and evidence only.
- `app/build.gradle.kts`, `gradle/libs.versions.toml` - expected **no change**; if a dependency is unavoidable, record the reason and do not add a Markdown or Navigation 2 dependency.
- `app/objectbox-models/default.json` - expected **no change**; this feature must not alter the schema.
- `init.sh`, `AndroidManifest.xml`, backup rules, permissions - no change.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` (Editor, Note Card, Empty and Error States, Layout, Shapes, Accessibility Baseline).
- Screens or states affected: Notes list (loading, empty, populated), note card (normal, delete action), delete snackbar (Undo), editor (new, existing, unsaved, saving, saved, error), formatting toolbar, preview mode, light and dark theme, 320 dp width and 1.3x font scale in previews.
- New design artifact required: no. Use the existing emerald/product, surface-container and on-surface tokens; do not introduce AI/cyan accents, cloud/sync affordances, fake counts or fake index claims. The editor is full-screen with a pinned top bar and a bottom toolbar above the IME; the note card uses 24 dp radius and `surfaceContainer`; the FAB stays "New note".
- Deliberate deviation to record: the DESIGN.md editor status row mentions index state, but indexing is not implemented in this slice. Show word count and save status only; the index-state pill belongs to `note-chunking-and-index-state`.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - this feature establishes reactive note observation, the `feature/notes` ViewModel layer, the `NoteEditor(noteId)` route, editor-owned insets, the autosave/debounce and undo-delete policies, and the in-house Markdown renderer.
- `CONSTRAINTS.md`: not needed - the file does not exist and no new durable MUST/MUST NOT rule is introduced beyond what `ARCHITECTURE.md`, `DESIGN.md` and the no-network/backup rules already cover. Do not create a second rules file.
- `AGENTS.md`: not needed - the startup path and verification commands are unchanged (`testDebugUnitTest`, `connectedDebugAndroidTest`, screenshot tasks and `./init.sh` already exist).
- `DESIGN.md`: not needed - the note card, editor toolbar, status row, empty states and accessibility baseline are already defined; no token changes.
- `docs/domain-model.md`: not needed - note fields, soft-delete/restore/purge, title fallback and `STALE`/`NOT_INDEXED` semantics already describe this behavior.
- `docs/technical-discovery.md`: update - record the in-house Markdown subset, the repository revision Flow, the 500 ms autosave debounce, the 5-second undo window and the Nav3 basic ViewModel factory choice.
- `docs/risks-and-open-questions.md`: update - resolve the Markdown-rendering and undo-duration questions; record the process-death autosave limit and the ViewModel/back-dispatch risk.
- `CONTEXT.md`, `docs/build-brief.md`: not needed - no new domain term or product scope.

## Risks And Mitigations

- **ObjectBox observation surface.** The accepted repository exposes no Flow. Implement a `MutableStateFlow<Long>` revision bumped after every write and `observeActive() = revision.map { queryActive() }.flowOn(ioDispatcher)`. This is deterministic for the single-writer singleton repository and avoids new ObjectBox reactive-query APIs. If a later feature writes through another path, upgrade to ObjectBox `Query.subscribe()` or emit on the shared invalidation channel.
- **Navigation 3 + Hilt factory wiring.** The shell removed `hilt-navigation-compose`. Use the Nav3 basic factory recipe plus a Hilt `@EntryPoint`; verify `viewModel(factory = ...)` resolves against the decorated entry's ViewModelStore. Do not add Navigation 2.
- **System back flush.** `NavDisplay(onBack = ...)` is the global handler; the editor must intercept its own back with `BackHandler { viewModel.flushThen(onBack) }`. Test both top-bar back and `Espresso.pressBack()`; if the host test cannot dispatch system back reliably, keep the top-bar assertion and cover system back manually, recording the deviation.
- **Autosave races.** Use a debounce job plus a `Mutex` and compare the saved snapshot with current state. A save that finishes while new edits exist must leave `UNSAVED` and schedule another save.
- **Undo timing determinism.** Keep the 5-second window in `NotesViewModel`, not in the snackbar. Unit-test it with `StandardTestDispatcher` and `advanceTimeBy(5_000)`; the instrumented test may wait 5.5 s, but the deterministic proof is the ViewModel test.
- **Process death while soft-deleted.** A pending undo does not survive a restart. `purgeDeletedBefore(Long.MAX_VALUE)` on ViewModel init finalizes leftover deletes; document that undo is session-scoped.
- **Screenshot flakiness.** Relative timestamps must be deterministic: use a small resource-based formatter and fixed `nowMillis` fixtures in previews, not locale-sensitive `DateUtils` output. Use a 400x800 preview plus a 320x640/1.3x preview; do not reconfigure the emulator.
- **Existing navigation test data.** Once Notes is real, `newNotePushesEditor...` leaves a note. Add an instrumented Hilt entry point and purge active + soft-deleted notes in `@Before`/`@After`, then wait for the list/editor instead of asserting immediately.
- **Empty notes.** A new note is created immediately; if the user backs out without typing, an "Untitled" empty note remains. This follows the domain-model empty-note rule and avoids losing a just-created row; do not auto-delete silently.
- **Scope creep.** Do not implement tags, search, indexing, AI, trash, confirmation dialogs, or rich text; keep the Markdown parser limited to the listed syntax.

## Implementation Plan

1. Load `testing-setup`, `navigation-3` and `edge-to-edge`; run `./init.sh` from Git Bash and confirm the baseline.
2. Extend `NoteRepository`/`NoteRepositoryImpl` with observation and `purgeDeletedBefore`; add `NoteRepositoryObservationTest`.
3. Add `NotesViewModel`, `NoteEditorViewModel`, state models, factories and the Hilt entry point; add JVM ViewModel tests with a fake repository and virtual time.
4. Add the Markdown block parser, inline renderer, formatting insertion helper and their unit tests.
5. Build the stateless `NotesScreen`/`NoteCard` with loading/empty/list states, snackbar host, delete/undo callbacks and test tags.
6. Build the stateless `NoteEditorScreen` with title/body fields, formatting toolbar, preview, word count, save status, IME insets and back-flush wrapper; delete the placeholder.
7. Update `NavigationKeys.kt`/`Navigation.kt` for `NoteEditor(noteId)`, ViewModel factories and bottom-bar visibility; update the shell screenshot call sites.
8. Add English/Spanish strings and vector drawables; update `AppNavigationTest` cleanup and add `NoteEditorCrudTest`.
9. Add screenshot previews, generate references, run the comparison, lint and `./init.sh`.
10. Manually verify create/edit/back/system back, undo/expiry, process restart, IME and dark/320 dp previews on `emulator-5554` without wiping or reconfiguring it; capture evidence.
11. Update `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json` with evidence.

## Implementation Tasks

- [x] Run `./init.sh` from Git Bash and record the green baseline.
- [x] Add `observeActive()` and `purgeDeletedBefore()` to the repository and prove them with a JVM ObjectBox test.
- [x] Add `NotesViewModel`/`NoteEditorViewModel`, state models, factories, Hilt entry point and unit tests for debounce/undo/cleanup.
- [x] Add the in-house Markdown parser, formatting helper and preview renderer with tests.
- [x] Implement the data-backed Notes list, note card, loading/empty states, delete snackbar and undo.
- [x] Implement the editor with title/body, autosave, flush-on-back, formatting toolbar, preview and IME insets.
- [x] Update the typed `NoteEditor(noteId)` route, ViewModel scoping and bottom-bar visibility.
- [x] Add localized strings/drawables and remove the placeholder editor.
- [x] Update `AppNavigationTest` cleanup and add the `NoteEditorCrudTest` create/edit/restart/undo/expiry coverage.
- [x] Add screenshot previews/references for list, editor and preview in light/dark/320 dp/1.3x.
- [x] Run unit, connected, screenshot and lint verification; capture evidence.
- [x] Update durable docs, `PROGRESS.md` and `feature_list.json`.

## Verification Plan

Use Git Bash (`C:\Program Files\Git\bin\bash.exe`) for every Gradle command. Redirect output to a file and inspect the file; never pipe `gradlew` through PowerShell cmdlets. Run from the repository root (Git Bash path shown) and set `ANDROID_SERIAL=emulator-5554` for device work.

- **Baseline:** `./init.sh` exits `0` and prints "Baseline verification passed."; it must remain `gradlew --version` + `assembleDebug` and must not start an emulator or long-running process.
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && ./init.sh > /tmp/thoughts-init.log 2>&1; code=$?; tail -n 80 /tmp/thoughts-init.log; exit $code'
  ```
- **JVM tests:** `./gradlew :app:testDebugUnitTest` exits `0`; the new suites cover `NoteRepository` observation/cleanup, `NotesViewModel` create/undo/expiry cleanup, `NoteEditorViewModel` debounce/flush/index-state and Markdown parsing.
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && ./gradlew :app:testDebugUnitTest > /tmp/thoughts-unit.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-unit.log; exit $code'
  ```
- **Compose UI / restart / undo (required):** with `emulator-5554` online and no wipe/reconfiguration:
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && adb -s emulator-5554 get-state && export ANDROID_SERIAL=emulator-5554 && ./gradlew :app:connectedDebugAndroidTest > /tmp/thoughts-connected.log 2>&1; code=$?; tail -n 200 /tmp/thoughts-connected.log; exit $code'
  ```
  Expected: `AppNavigationTest` still passes and `NoteEditorCrudTest` reports `tests=3` (or more) with `failures=0`; the tests prove create/edit, note survival across activity relaunch, delete + Undo restore and delete + window expiry purge.
- **Process restart proof (required for the "app restart" wording):** create a note manually, then:
  ```bash
  adb -s emulator-5554 shell am force-stop com.thoughts.app
  adb -s emulator-5554 shell am start -W -n com.thoughts.app/.MainActivity
  sleep 2
  adb -s emulator-5554 shell uiautomator dump /sdcard/window.xml
  adb -s emulator-5554 pull /sdcard/window.xml /tmp/window.xml
  grep -q "Groceries" /tmp/window.xml
  adb -s emulator-5554 exec-out screencap -p > /tmp/thoughts-restart.png
  ```
  Capture the screenshot as evidence. Do not use `pm clear`, `emulator -wipe-data`, `avdmanager`, or AVD reconfiguration.
- **Screenshot suite:**
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && ./gradlew :app:updateDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-screenshot-update.log 2>&1; code=$?; tail -n 120 /tmp/thoughts-screenshot-update.log; exit $code'
  ```
  then
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && ./gradlew :app:testDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-screenshot-test.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-screenshot-test.log; exit $code'
  ```
  Expected: new references in `app/src/screenshotTestDefaultDebug/reference/` for populated Notes light/dark, 320 dp/1.3x, editor light/dark, preview and Markdown showcase; comparison passes.
- **Lint:** `./gradlew :app:lintDebug` exits `0` with no new errors (existing known warnings may remain):
  ```bash
  "C:\Program Files\Git\bin\bash.exe" -lc 'cd /d/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/note-editor-crud && ./gradlew :app:lintDebug > /tmp/thoughts-lint.log 2>&1; code=$?; tail -n 120 /tmp/thoughts-lint.log; exit $code'
  ```
- **Manual checks:** top-bar back and system back flush an edit; the bottom bar disappears in the editor and returns with Notes selected; undo restores; expiry purges; the keyboard does not cover the toolbar; dark and 320 dp/1.3x are covered by screenshot previews without changing the emulator. Record the process-restart screenshot and any manual UI observations under `docs/artifacts/note-editor-crud/`.
- No persistent E2E framework exists in this repository (no UI Automator/Appium, and `init.sh` must stay non-blocking). The Compose instrumented tests plus the screenshot suite plus the ADB force-stop check are the strongest available coverage; do not add a new E2E framework for this slice.

## Evidence To Capture

- `./init.sh` exit status and the "Baseline verification passed." line.
- `:app:testDebugUnitTest` result lines and the new test names (repository observation/cleanup, ViewModel debounce/undo, Markdown parsing).
- `:app:connectedDebugAndroidTest` result counts for `AppNavigationTest` and `NoteEditorCrudTest`, including the create/edit, activity-relaunch, undo-restore and expiry-purge tests.
- The ADB `uiautomator dump`/screenshot proving the note survives a force-stop/restart; file path under `docs/artifacts/note-editor-crud/`.
- Screenshot comparison output and the committed reference directory path.
- Manual observations for editor IME/back/toolbar and undo snackbar.
- `feature_list.json` evidence entries and the `PROGRESS.md` session log, including any deviation from this spec.

## Validator Checklist

- [x] Implementer and validator loaded `.agents/skills/testing-setup/SKILL.md`, `.agents/skills/navigation-3/SKILL.md` and `.agents/skills/edge-to-edge/SKILL.md`.
- [x] Implementation stays inside this feature's scope: no tags UI, search, AI, indexing/embedding, export/import, rich text, folders, images, voice, cloud or accounts.
- [x] `Note`, `NoteRepository`, `NoteRepositoryImpl`, `NoteEntity` and `NoteMapper` are reused; no second database/DAO and no ObjectBox schema change.
- [x] The Notes list is data-backed, ordered by `updatedAt`, excludes soft-deleted notes and shows loading/empty/populated states; the FAB creates a note and opens the typed editor route.
- [x] Autosave uses a 500 ms debounce, single-flight saves, `STALE`/`NOT_INDEXED` markers, and flushes on top-bar back, system back and `ON_STOP`.
- [x] Delete uses the 5-second undo window, restores on Undo, purges on expiry/dismiss, handles only one pending delete and cleans expired soft deletes on ViewModel init.
- [x] Markdown support is limited to the listed syntax; preview is read-only; the toolbar inserts Markdown and does not implement WYSIWYG; no new Markdown dependency.
- [x] The editor is full-screen, the app bottom bar is hidden only while the editor is visible, and IME/navigation-bar insets do not double-pad or hide the toolbar.
- [x] English and Spanish copy exists for all new strings; Spanish is translated.
- [x] `AppNavigationTest` is updated and green with per-test note cleanup; `NoteEditorCrudTest` and the screenshot suite pass on `emulator-5554`.
- [x] No new permission, network call, backup change, telemetry dependency or emulator wipe/reconfiguration was introduced.
- [x] `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json` reflect the implemented behavior, decisions and evidence.
- [x] `feature_list.json` was not advanced to `passing`/`accepted` without the required evidence.

## Implementation Notes (as built)

- Repository observation: `NoteRepositoryImpl` bumps a `MutableStateFlow<Long>` revision after every
  note write and maps it to `queryActive()` on `@IoDispatcher`; no ObjectBox reactive query was
  needed and the schema is unchanged. `purgeDeletedBefore(cutoff)` deletes soft-deleted rows through
  the existing `deletedAt` index. Proven by `NoteRepositoryObservationTest` (5 tests).
- Navigation wiring: `NotesEntryPoint` is a Hilt `@EntryPoint` exposing `NoteRepository`, read once in
  `Navigation.kt` with `EntryPointAccessors.fromApplication`. `NotesViewModel` and
  `NoteEditorViewModel` use the Nav3 basic factory (`viewModel(factory = ...)`) and the existing
  `rememberViewModelStoreNavEntryDecorator()` scopes them per `NavEntry`; no `hilt-navigation-compose`
  and no Navigation 2 were added. `NoteEditor` is now `data class NoteEditor(val noteId: Long)`.
- Autosave/undo: `AUTOSAVE_DEBOUNCE_MS = 500L` with a `Mutex` for single-flight saves;
  `UNDO_DELETE_WINDOW_MS = 5_000L` owned by `NotesViewModel`. JVM tests use
  `StandardTestDispatcher` + `advanceTimeBy`, so the timings are deterministic; the instrumented
  test waits past the real 5-second window for expiry.
- Markdown: the in-house parser/renderer supports headings, bold, italic, unordered and ordered
  lists, read-only checklists, links as styled text, inline code and fenced code blocks. Nested
  lists, tables, images, HTML and interactive checkboxes are explicitly out of scope. Toolbar
  actions insert Markdown; the preview is read-only.
- Screenshot references: `app/src/screenshotTestDefaultDebug/reference/com/thoughts/app/ui/NotesScreenshotTestKt/`
  contains populated Notes light/dark, empty Notes, 320 dp/1.3x, editor light/dark, preview mode and
  the Markdown showcase; the shell references changed only because the Notes screen is now
  data-backed. `testDebugScreenshotTestDefaultTestSuite` passes.
- Process restart: `docs/artifacts/note-editor-crud/process-restart.png` and `.xml` prove a note
  listing "Groceries" survives `am force-stop` + `am start` on `emulator-5554`. Manual IME/back
  artifacts (`editor-groceries-ime.png`, `after-system-back.xml`, ...) were captured without wiping
  or reconfiguring the AVD; see `docs/artifacts/note-editor-crud/manual-checks.md`.
