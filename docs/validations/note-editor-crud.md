# Validation: note-editor-crud

- Feature id: `note-editor-crud`
- Worktree / branch: `my_thoughts-worktrees/note-editor-crud` / `feature/note-editor-crud`
- Spec: `docs/specs/note-editor-crud.md`
- Validated on: 2026-11-07 (independent re-run)
- Verdict: **accept**

## Skills loaded

The validator loaded and applied, before reviewing the feature:

- `.agents/skills/testing-setup/SKILL.md`
- `.agents/skills/navigation-3/SKILL.md`
- `.agents/skills/edge-to-edge/SKILL.md`

The spec also lists `android-cli` as reference-only; it was not needed beyond `adb` state/screenshot inspection.

## Scope assessment

In scope and implemented: create/edit/soft-delete Markdown notes with title, plain-Markdown body, 500 ms
autosave, flush on back/stop, 5-second undo delete, list/card/empty/loading states, read-only Markdown
preview and formatting insertion.

Out of scope and correctly absent: tags UI/filtering, search, AI/transform/Ask AI, chunking,
embedding/WorkManager indexing, index-state UI, export/import, rich text/WYSIWYG, tables/images/HTML,
folders, voice, cloud/sync/accounts. The editor only writes the existing `IndexState.STALE` /
`IndexState.NOT_INDEXED` marker on save; it does not chunk or embed. No new product surface was added to
the shell beyond hiding the bottom bar while `NoteEditor(noteId)` is visible.

The only product-code files touched are the notes repository (observation + expired-delete cleanup),
`feature/notes`, `ui/notes` (including `markdown/`), the nav keys/wiring, ES/EN strings, vector drawables,
the debug/instrumented test entry point, and tests. `Note`, `NoteEntity`, `NoteMapper` and the other
repositories were not modified.

## Verification actually run

All Gradle invocations were run from Git Bash (`C:\Program Files\Git\bin\bash.exe`) with
`--no-daemon` and output redirected to log files under `/tmp`. I did **not** run `./init.sh` because it
invokes `gradlew` without `--no-daemon` (the task requires `--no-daemon` for every Gradle call); I ran
its baseline `assembleDebug` task with `--no-daemon` instead. Results were read from the XML reports, not
from `feature_list.json`.

| Command | Result | Counts (from XML) |
| --- | --- | --- |
| `:app:testDebugUnitTest --rerun` | BUILD SUCCESSFUL | 13 suites / 56 tests / 0 failures / 0 errors / 0 skipped |
| `:app:connectedDebugAndroidTest` (`emulator-5554`) | BUILD SUCCESSFUL | 10 tests / 0 failures / 0 errors — `AppNavigationTest` 7, `NoteEditorCrudTest` 3 |
| `:app:testDebugScreenshotTestDefaultTestSuite` | BUILD SUCCESSFUL | 13 preview cases / 0 failures — `AppShellScreenshotTestKt` 5, `NotesScreenshotTestKt` 8 |
| `:app:assembleDebug :app:lintDebug` | BUILD SUCCESSFUL | lint 0 errors / 11 warnings (all warnings) |

Unit suites: `NoteRepositoryObservationTest` 5, `NotesViewModelTest` 8, `NoteEditorViewModelTest` 8,
`MarkdownParserTest` 8, `MarkdownEditingTest` 7, plus the pre-existing repository/shape suites (56 total).
Connected: `createsAndEditsNote`, `noteSurvivesActivityRelaunch`,
`deleteUndoRestoresAndExpiryPurges`; `AppNavigationTest` 7 including the renamed
`newNotePushesEditorAndBackReturns`. Screenshot: populated light/dark, empty, 320 dp/1.3x, editor
light/dark, preview mode, Markdown showcase.

These match the implementer's recorded counts. Fresh XML timestamps: connected
`2026-11-07T01:19:43`, screenshot `2026-11-07T01:20:10Z`+, unit result files written during this run.

Artifacts checked: `docs/artifacts/note-editor-crud/process-restart.{png,xml}` (the `uiautomator` dump
contains `Groceries`, its excerpt, `4 minutes ago`, and the three bottom destinations after
`am force-stop` + `am start`); `after-system-back.{png,xml}` (Notes list after system back);
`editor-groceries-ime.{png,xml}` (editor with `Groceries`, body, `7 words`, `Saved`); `manual-checks.md`.

## Findings by severity

No blocking, high or medium findings.

### Low

1. **Missing `notes_empty_title` test tag.** The spec's stable-tag list includes `notes_empty_title`,
   but `EmptyNotesContent` in `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt:157` does not
   set it. The empty state is still asserted by localized text in `AppNavigationTest` and
   `NoteEditorCrudTest`, so behavior/coverage is unaffected; this is a plan deviation only.
2. **Stray untracked `app/objectbox-models/default.json.bak`.** It is byte-for-byte identical to the
   committed schema file (SHA-256 equal to `HEAD`) and must not be committed. The schema file content is
   unchanged (verified hash-equal to `HEAD`); the `M` status is CRLF working-tree noise only. Remove the
   `.bak` before the orchestrator commits.
3. **Back-flush integration coverage.** `flushThen` is unit-tested and wired to top-bar back, system back
   (`BackHandler`) and `ON_STOP`; system back is covered manually. There is no instrumented test that
   types an edit and immediately presses back inside the 500 ms window. The spec explicitly permits
   manual system-back coverage, so this is acceptable, not a failure.
4. **Unused `PendingDelete.displayTitle`.** The snackbar shows a generic "Note deleted" message, so the
   captured display title is never read. Cosmetic dead state.
5. **Undo window across activity recreation (documented risk).** `NotesViewModel.init` purges any
   soft-deleted row unconditionally; it assumes the per-entry ViewModel survives configuration changes.
   The spec already scopes undo to a live ViewModel and records this risk in
   `docs/risks-and-open-questions.md`; no test covers rotation during an open undo window.

## Evidence legitimacy

The implementer's numbers are accurate. Verified directly from
`app/build/test-results/testDebugUnitTest/*.xml` (13 suites, 56 tests), the connected
`app/build/outputs/androidTest-results/connected/debug/TEST-...xml` (`testsuites tests="10"
failures="0"` with 7 + 3 cases), the screenshot result XMLs (5 + 8 cases, 0 failures), and
`app/build/reports/lint-results-debug.xml` (11 warnings, 0 errors). The screenshot reference PNGs are
non-blank (varied sampled colors, expected 1050x2100 and 840x1680 dimensions). No claim in
`feature_list.json` exceeds the evidence.

## Documentation / harness assessment

- `ARCHITECTURE.md` gained a coherent *Notes Feature* section (stateful routes vs. stateless screens,
  Nav3 basic factory + Hilt entry point + per-entry VM scoping, autosave/undo policy, in-house Markdown)
  and updates the persistence/verification sections. It stays boundary-oriented, not a file inventory.
- `docs/technical-discovery.md` records observation, autosave/undo, Markdown and test decisions.
- `docs/risks-and-open-questions.md` resolves the Markdown/undo questions and adds the process-death,
  single-writer observation and back-dispatch risks.
- `PROGRESS.md` Session 010 accurately summarizes the implementation, commands and evidence.
- `feature_list.json` is `passing` with evidence that matches the artifacts; it is not `accepted`
  (the orchestrator persists acceptance).
- `AGENTS.md`, `DESIGN.md`, `docs/domain-model.md` and `CONSTRAINTS.md` correctly needed no change per
  the spec. No misleading docs found.

Navigation-3 and edge-to-edge application both match the selected skills: typed
`@Serializable data class NoteEditor(val noteId: Long)`, `entry<NoteEditor> { key -> ... }`, the
Nav3 basic `ViewModelProvider.Factory` with a Hilt `@EntryPoint`, `rememberViewModelStoreNavEntryDecorator`
per-entry scoping, and a single safeDrawing inset supplied once by the editor `Scaffold` (no second
`imePadding`/`safeDrawingPadding`).

## Security review summary

No blocking or notable security issues in this feature slice.

- `AndroidManifest.xml`, backup rules, permissions and `init.sh` are unchanged; no `INTERNET`, no new
  permission, no telemetry dependency, no new dependency at all (`app/build.gradle.kts` and
  `gradle/libs.versions.toml` unchanged).
- Fully local ObjectBox persistence through the existing single `BoxStore`; no second database/DAO and
  no schema change (schema file content hash-equal to `HEAD`).
- Delete/purge reuses the existing cascade (`chunks`, `embeddings`, `noteTags`, then the note) so a
  purge does not orphan rows; expired-delete cleanup goes through the existing `deletedAt` index.
- Links render as styled text only (no navigation, no WebView), preview is read-only, and there is no
  import/export or file-system surface. No secrets or note content are logged.

## Checklist Results

| # | Validator Checklist item | Result | Evidence |
| --- | --- | --- | --- |
| 1 | Implementer and validator loaded `testing-setup`, `navigation-3`, `edge-to-edge` | ✅ | Validator loaded all three this session; implementation matches the Nav3 basic-factory/typed-route and single-inset guidance. |
| 2 | Scope limited to create/edit/delete Markdown notes | ✅ | Diff contains only notes CRUD, editor, Markdown preview/insertion, strings/drawables and tests; no tags/search/AI/indexing/export/rich text/folders/images/voice/cloud. |
| 3 | Reuse `Note`/`NoteRepository`/`NoteRepositoryImpl`/`NoteEntity`/`NoteMapper`; no second DB/DAO; no schema change | ✅ | Only repository observation + `purgeDeletedBefore` added; entity/mapper untouched; `default.json` content SHA-256 equal to `HEAD`. |
| 4 | Data-backed list ordered by `updatedAt`, excludes soft-deleted, loading/empty/populated; FAB creates note and opens typed route | ✅ | `NoteRepositoryImpl.queryActiveNotes()` filters `deletedAt IS NULL`, orders `updatedAt DESC`; `NotesViewModel` collects `observeActive()`; tests + screenshot references; `createNote` → `NoteEditor(id)`. |
| 5 | 500 ms autosave, single-flight, `STALE`/`NOT_INDEXED`, flush on top-bar/system back/`ON_STOP` | ✅ | `AUTOSAVE_DEBOUNCE_MS = 500L`, `saveMutex`, `body.isBlank()` → `NOT_INDEXED` else `STALE`; `flushThen` on both back paths + `ON_STOP` observer; `NoteEditorViewModelTest` covers debounce/flush/index state. |
| 6 | 5 s undo window: restore, purge on expiry/dismiss, one pending delete, cleanup on init | ✅ | `UNDO_DELETE_WINDOW_MS = 5_000L`; `deleteNote`/`undoDelete`/`commitPendingDelete`; `purgeDeletedBefore(Long.MAX_VALUE)` on init; `NotesViewModelTest` + `deleteUndoRestoresAndExpiryPurges`. |
| 7 | Markdown limited to listed syntax, read-only preview, toolbar inserts, no new Markdown dependency | ✅ | `MarkdownParser` supports headings/bold/italic/unordered/ordered/checklist/link/inline+fenced code; preview is `Text`-only; `MarkdownEditing` inserts markers; build files unchanged; `MarkdownParserTest`/`MarkdownEditingTest`. |
| 8 | Editor full-screen, bottom bar hidden only in editor, insets do not double-pad/hide toolbar | ✅ | `Navigation.kt` hides `AppBottomBar` when `currentRoute is NoteEditor`; `NoteEditorScreen` uses one `WindowInsets.safeDrawing` + `consumeWindowInsets`; IME artifact shows toolbar above keyboard. |
| 9 | ES/EN copy exists for all new strings; Spanish translated | ✅ | Both `values/strings.xml` and `values-es/strings.xml` add matching strings/plurals (ES includes `many`); placeholder editor strings removed. |
| 10 | `AppNavigationTest` updated + green with per-test cleanup; `NoteEditorCrudTest` and screenshots pass on `emulator-5554` | ✅ | Fresh runs: connected 10/10 (AppNavigationTest 7, NoteEditorCrudTest 3), screenshots 13/13; `@Before`/`@After` `clearNotes()` purge active + soft-deleted notes. |
| 11 | No new permission, network call, backup change, telemetry dependency or emulator wipe/reconfiguration | ✅ | Manifest/backup/`init.sh`/build files unchanged; artifacts captured on the existing `emulator-5554` without wipe; `manual-checks.md` states no reconfiguration. |
| 12 | `ARCHITECTURE.md`, `technical-discovery`, `risks-and-open-questions`, `PROGRESS.md`, `feature_list.json` reflect behavior/decisions/evidence | ✅ | All five updated coherently; counts in `feature_list.json` verified against XML reports. |
| 13 | `feature_list.json` not advanced to `passing`/`accepted` without required evidence | ✅ | Status is `passing` with evidence that matches the actual unit/connected/screenshot/lint artifacts; not yet `accepted`. |
