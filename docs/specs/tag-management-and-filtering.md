# Feature Implementation Spec: Manage tags and filter notes

## Source Feature

- `id`: `tag-management-and-filtering`
- `area`: `notes`
- `depends_on`: `objectbox-domain-storage` (`accepted`), `note-editor-crud` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`
- Worktree / branch: `my_thoughts-worktrees/tag-management-and-filtering` / `feature/tag-management-and-filtering`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 1* (inventory the existing JUnit 4 + Compose + ObjectBox setup), *Step 5* (unit tests for the new repository observation, pure list builder and ViewModels), *Step 8* (screen-level screenshot states for tag chips and filter states), *Step 9* (Compose behavior tests, including activity-recreation state restoration), *Step 10* (navigation/back and tab-switch behavior) and *Step 11* (narrow width and font-scale coverage). Deviation: ObjectBox repository tests stay local JVM tests with `ObjectBoxTestBase`; they are not moved to SQLite/Room or to the emulator.
- `.agents/skills/jetpack-compose-performance/SKILL.md` - required. Apply *Category 1* (do not add `@Immutable`/`@Stable` to models containing `List`/`Set`; keep state reads local), *Category 3* (primitive `key` and `contentType` for every `LazyColumn`/`LazyRow` item; use a non-lazy small list/`FlowRow` for per-card tags instead of nested lazy layouts; resolve `CompositionLocal`s outside lazy items) and *Category 5* (collect the ViewModel `StateFlow` once at screen level; no per-item flow collection or effects).
- `.agents/skills/edge-to-edge/SKILL.md` - required for the new tag text field in the editor. Keep the existing single-inset rule: the editor `Scaffold` already passes `WindowInsets.safeDrawing` through `innerPadding`; do not add `imePadding()` or `safeDrawingPadding()` on top. Verify the tag field and add button stay above the IME.
- `.agents/skills/navigation-3/SKILL.md` - required for the Hilt entry-point/factory wiring and for the filter-persistence contract. Read `references/android/guide/navigation/navigation-3/recipes/passingarguments.md` (basic `ViewModelProvider.Factory` variant) and `multiple-backstacks.md` (per-entry ViewModel scoping and tab switches). No new route is added.

Evaluated and not selected:

- `android-permissions-security`: no permission, credential, storage, or network surface changes.
- `adaptive` / `navigation-event` / `feature-flow` / `r8-analyzer` / `anr-audit-and-fix`: no adaptive layout, navigation result/event, new workflow, release/minification, or heavy-background-work change.
- No ObjectBox-specific skill and no tag/chip-specific skill exist under `.agents/skills/`. Follow the accepted `docs/specs/objectbox-domain-storage.md` repository and test patterns.
- `.agents/skills/android-cli/SKILL.md` is reference-only for `adb`/emulator inspection. Do not start, wipe, or reconfigure `emulator-5554`.

## Goal

Deliver the first organization workflow for notes. A user can add one or more free-form tags to a note in the existing editor, remove them, see tags on note cards, and filter the Notes list by one or more tags. Multiple selected tags use AND (intersection): a note is visible only when it has every selected tag. Tag names are unique case-insensitively and resolve to the existing tag, so `Work`, `work`, and `WORK` are one tag.

The feature reuses the accepted `Tag`, `NoteTag`, `TagRepository`, `NoteTagRepository`, their ObjectBox entities and mappers, the data-backed Notes list, the `NoteEditor(noteId)` route and the existing `feature/notes` ViewModels. It adds only the observation surfaces and UI the workflow needs. It does not change the ObjectBox schema, add a second persistence path, or implement search, AI, export/import, or global tag administration.

## Non-Goals

- No global tag manager screen, tag rename UI, tag delete UI, tag colors, nested tags, tag hierarchy, or folders.
- No tag suggestions/autocomplete, auto-tagging, AI-generated tags, tag counts, or bulk tag operations.
- No search field or query-plus-tag combination (`home-search`). Only tag filtering is added here.
- No saved/named filters, OR filters, "untagged" filter, or filter ordering controls.
- No process-death persistence of the filter selection. Filters live in the `NotesViewModel` for the current app process; a process restart starts unfiltered.
- No change to note ordering or `Note.updatedAt`/`indexState` when tags change. Tag edits are metadata edits, not content edits.
- No deletion of a `Tag` row when its last note link is removed. Unused tags remain in the database but are not offered in the filter row.
- No change to soft-delete/undo/autosave semantics, except that the editor's back flush also waits for an in-flight tag write.
- No export/import, backup change, new permission, `INTERNET`, new network call, new dependency, or new ObjectBox index/entity.
- No emulator wipe, factory reset, `pm clear`, AVD creation, or display/locale/font-scale reconfiguration of `emulator-5554`.
- No change to `init.sh`; it stays non-blocking.

## Job Story

When I write notes across different parts of my life,
I want to label them with free-form tags and narrow the Notes list to one or more of those labels,
so I can find a group of related notes quickly without folders, accounts, or search syntax.

## Users And Permissions

- Single local app user: can create, attach, and detach tags on their own notes, and filter their own active notes. There are no accounts, roles, or shared resources.
- Tags are free-form; the user types a name and the app resolves it case-insensitively to the existing tag.
- All tag data stays in the app-private ObjectBox database. Auto Backup remains disabled; no permission change.
- Developer/agent: can run JVM tests, the Compose instrumented tests on `emulator-5554`, the screenshot suite, lint and `./init.sh`.

## Acceptance Scenarios

### Scenario 1: Add a tag in the editor

Given an existing note opened in the editor
When I type `Work` in the tag field and submit it
Then the tag is attached immediately, a `Work` chip appears in the editor, and after I go back the note card shows `Work` and the Notes filter row offers `Work`.

### Scenario 2: Add a second tag and resolve case-insensitively

Given a note already tagged `Work`
When I add ` work ` and then `WORK`
Then no second tag row is created, the note still has exactly one `Work` chip, and the stored display name remains `Work` (the first spelling).

### Scenario 3: Remove a tag

Given a note tagged `Work`
When I tap the remove action on its `Work` chip in the editor
Then the note-tag link is removed immediately, the chip disappears, and after I go back the card no longer shows `Work`; if no other active note uses `Work`, the filter row no longer offers it. The `Work` tag row itself is kept.

### Scenario 4: Blank and duplicate submissions are harmless

Given the editor tag field
When I submit only whitespace, or submit a tag already attached to the note
Then a blank submission is ignored (no tag, input cleared) and a duplicate submission keeps exactly one chip (the relation is idempotent).

### Scenario 5: Filter by one tag

Given active notes A (`Work`), B (`Work`, `Urgent`), and C (`Personal`)
When I select the `Work` filter chip
Then A and B are visible and C is hidden; the note order stays `updatedAt` descending.

### Scenario 6: Filter by two tags uses AND

Given the same notes and `Work` already selected
When I also select `Urgent`
Then only B is visible, because a note must have every selected tag. Selecting `Work` and `Personal` instead produces no matches.

### Scenario 7: Filtered empty state and clear

Given active notes exist but none has all selected tags
When the list renders
Then it shows "No notes match these tags" with a `Clear filters` action, not the no-notes empty state; clearing the filters shows every active note.

### Scenario 8: Filter state survives navigation and recreation

Given `Work` and `Urgent` selected
When I open the editor and return, switch to Transform and back to Notes, or recreate the activity
Then the same chips remain selected and the same filtered notes are shown. A process death resets the filter to "all notes" (documented limitation).

### Scenario 9: Tag changes do not reorder the list

Given a note whose `updatedAt` is older than another note
When I add or remove tags on the older note
Then `updatedAt` and the list order are unchanged; the card only gains or loses tag chips.

### Scenario 10: New note under an active filter

Given one or more tag filters are active
When I tap `New note`
Then the filters are cleared before the editor opens, so the newly created untagged note is visible when I return to the list.

### Scenario 11: Tag write failure

Given the repository rejects a tag write
When I submit or remove a tag
Then the editor shows a non-blocking "Could not update tags" message, keeps the typed input for a retry, and does not crash or leave a chip that is not persisted.

### Scenario 12: Delete and undo under a filter

Given a filtered list
When I delete a visible note and then tap Undo
Then the note returns only if it still matches the selected tags; its tags were never changed by delete/restore.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json` - one-feature workflow, accepted dependencies, this feature's three verification items.
- `CONTEXT.md`, `docs/domain-model.md`, `docs/build-brief.md`, `docs/technical-discovery.md`, `DESIGN.md`, `ARCHITECTURE.md` - Tag terminology, case-insensitive identity, note-tag relation, tag chip/filter design, package boundaries and verification surfaces.
- `docs/specs/objectbox-domain-storage.md`, `docs/validations/objectbox-domain-storage.md` - accepted schema, explicit `NoteTagEntity`, unique `TagEntity.normalizedName`, repository transaction patterns, `ObjectBoxTestBase`.
- `docs/specs/note-editor-crud.md`, `docs/validations/note-editor-crud.md` - accepted editor/list state, Nav3 basic factory + Hilt entry point, `NotesViewModel`/`NoteEditorViewModel`, test tags, screenshot suite, known low findings (`notes_empty_title` tag missing).
- `app/src/main/kotlin/com/thoughts/app/domain/model/{Tag,NoteTag,TagNames}.kt`, `domain/repository/{TagRepository,NoteTagRepository,NoteRepository}.kt` - existing models and CRUD surfaces.
- `app/src/main/kotlin/com/thoughts/app/data/repository/{TagRepositoryImpl,NoteTagRepositoryImpl,NoteRepositoryImpl,ObjectBoxRepository}.kt` - `getOrCreate` normalization, idempotent `add`, unique constraint, revision-flow observation precedent, transactional purge.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/{TagEntity,NoteTagEntity}.kt` - unique `normalizedName`, indexed `noteId`/`tagId`.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/{NotesViewModel,NotesUiState,NoteEditorViewModel,NoteEditorUiState,NotesEntryPoint}.kt` - current list/editor state, delete/undo, autosave, factories and Hilt entry point.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/{NotesScreen,NotesRoute,NoteCard,NoteEditorScreen,NoteEditorRoute}.kt` - stateless screens, loading/empty/list states, card layout, editor toolbar and single-inset handling.
- `app/src/main/kotlin/com/thoughts/app/{Navigation,NavigationKeys}.kt` - typed `NoteEditor(noteId)` route, per-entry ViewModel scoping, bottom-bar visibility.
- `app/src/main/kotlin/com/thoughts/app/data/di/RepositoryModule.kt` - tag repositories are already bound.
- `app/src/test/kotlin/com/thoughts/app/data/{ObjectBoxTestBase,TagRepositoryTest,NoteTagRepositoryTest,NoteRepositoryObservationTest}.kt` - accepted JVM test patterns.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/{NotesViewModelTest,NoteEditorViewModelTest,FakeNoteRepository}.kt` - ViewModel test patterns and virtual time.
- `app/src/androidTest/kotlin/com/thoughts/app/{notes/NotesTestEntryPoint,notes/NoteEditorCrudTest,navigation/AppNavigationTest}.kt` - cleanup, UI interaction and navigation coverage.
- `app/src/debug/kotlin/com/thoughts/app/notes/NotesTestEntryPoint.kt` - debug-only Hilt entry point used by instrumented tests.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/{NotesScreenshotTest,AppShellScreenshotTest}.kt` - screenshot preview/reference pattern and current state fixtures.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml`, `res/drawable/*` - all copy is localized; icons are local vectors.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `init.sh`, `app/objectbox-models/default.json` - no new dependency/schema needed; Compose/Material 3, Hilt, ObjectBox and screenshot suite already configured.

### Existing Patterns To Follow

- Single `:app` module; `domain` is pure Kotlin, `data` owns ObjectBox, `ui` owns Compose, `feature` owns ViewModels/UI state. The UI never talks to ObjectBox directly.
- Repositories are `suspend`, run on `@IoDispatcher`, and use `store.callInTx` for multi-row writes. `TagRepositoryImpl.getOrCreate` trims and resolves through `normalizeTagName`; `NoteTagRepositoryImpl.add` is idempotent.
- Observation follows the accepted `NoteRepository.observeActive()` precedent: a `MutableStateFlow<Long>` revision counter bumped after successful writes, mapped to a query on the IO dispatcher. No ObjectBox reactive-query API.
- Navigation 3: `entry<Notes>` creates the Notes ViewModel; `entry<NoteEditor> { key -> ... }` creates the editor ViewModel; `rememberViewModelStoreNavEntryDecorator()` scopes each to its `NavEntry`.
- Screens stay stateless; `NotesRoute`/`NoteEditorRoute` are thin stateful wrappers.
- Every user-visible string exists in both `values/` and `values-es/`; Spanish is a real translation.
- Tests: JUnit 4 + `kotlinx-coroutines-test` for JVM; Compose `createAndroidComposeRule` for instrumented; Compose Preview Screenshot Testing with `updateDebugScreenshotTestDefaultTestSuite` / `testDebugScreenshotTestDefaultTestSuite`.
- Durable build constraints stay untouched: configuration cache off, ObjectBox codegen through `com.android.legacy-kapt`, `init.sh` non-blocking.

### Current Gaps

- `TagRepository` and `NoteTagRepository` have no observation surface; the list cannot react to tag creation, rename, attach, or detach.
- `NotesViewModel` only observes notes. `NotesUiState` has no tags, filter tags, selection, or visible/filtered split; `NoteCard` has no tag chips.
- `NoteEditorViewModel`/`NoteEditorUiState` have no tag loading, tag input, add/remove commands, or tag error state; the editor screen has no tag section.
- `NotesScreen` has no filter row, no filtered-empty state, and its no-notes title lacks the `notes_empty_title` test tag.
- `NotesEntryPoint` and the Nav3 factories only receive `NoteRepository`; the debug `NotesTestEntryPoint` exposes only `NoteRepository`.
- Instrumented cleanup removes notes but not tags, so tag tests would leak rows into other suites.
- No tag/filter strings, no close/check vector drawables, no tag/filter screenshot references, and no tag test fakes.

## Technical Approach

### Data layer: observation without schema change

Extend the domain repository interfaces only:

- `TagRepository.observeAll(): Flow<List<Tag>>` - emits the current tag list immediately, then after every successful `create`, `update` and `delete`; ordered by `normalizedName` (same order as `listAll()`).
- `NoteTagRepository.observeAll(): Flow<List<NoteTag>>` - emits all note-tag links immediately, then after every successful `add` that creates a row, `remove` that deletes one, and non-empty `deleteForNote`; ordered by `noteId`, then `tagId`.

Implement both with a per-repository `MutableStateFlow<Long>` revision counter, mirroring `NoteRepositoryImpl.observeActive()`. Do not add ObjectBox reactive queries, a shared event bus, a new entity/index, or a schema migration.

Cross-repository writes stay benign: `NoteRepositoryImpl.purge` deletes note-tag links inside its own transaction without bumping the `NoteTagRepositoryImpl` revision. The list builder below ignores links whose note is absent from `observeActive()` and tag ids that no longer exist, so stale link snapshots can never create a visible card, chip, or filter option. The next tag mutation or tag write re-queries and drops the stale rows. Record this in `docs/technical-discovery.md` and the risks doc rather than adding a shared invalidation channel in this slice.

The editor keeps calling the existing APIs:

1. `TagRepository.getOrCreate(trimmedName, now)` - resolves case-insensitively to the existing tag or creates one with the typed display name.
2. `NoteTagRepository.add(noteId, tag.id, now)` - idempotently attaches the tag.
3. `NoteTagRepository.remove(noteId, tagId)` - detaches only that note-tag link.
4. `NoteTagRepository.tagsForNote(noteId)` - initial editor tag load.

A crash between (1) and (2) can leave an unused tag row. That is harmless: it stays in `listAll()`, is not attached to a note, and is never offered in the filter row. Do not add a cross-repository transaction in this slice.

### Pure list builder and filter semantics

Add `feature/notes/NoteListBuilder.kt` with immutable inputs and a pure result. It is the single definition of tag display and filter semantics:

```
data class NoteListItem(val note: Note, val tags: List<Tag>)

data class NoteListContent(
  val items: List<NoteListItem>,          // every active note, updatedAt order preserved
  val visibleItems: List<NoteListItem>,   // items matching every selected tag
  val filterTags: List<Tag>,              // tags attached to at least one active note
  val effectiveSelectedTagIds: Set<Long>, // requested selection intersected with filterTags
)

fun buildNoteList(
  notes: List<Note>,
  tags: List<Tag>,
  links: List<NoteTag>,
  selectedTagIds: Set<Long>,
): NoteListContent
```

Rules:

- A note item's tags are links whose `noteId` is in the active note list and whose `tagId` exists in `tags`; sort each item's tags by `normalizeTagName(name)`.
- `filterTags` contains only tags used by at least one active note, sorted by `normalizeTagName(name)`. Unused/orphan tags are hidden.
- Filtering is AND: `effectiveSelectedTagIds.isEmpty()` -> all items; otherwise an item is visible iff every id in `effectiveSelectedTagIds` appears in that item's tag ids. There is no OR mode.
- Stale selected ids (tag deleted or no longer used by any active note) are removed. If that empties the selection, all notes become visible; a removed tag must not silently reappear later.
- Note order is exactly the `observeActive()` order (`updatedAt` descending). The builder never sorts by tags and never touches `Note.updatedAt`.
- Tag identity is by `Tag.id`; the UI never compares names, so case variants cannot split a filter.

`NotesViewModel` combines `noteRepository.observeActive()`, `tagRepository.observeAll()`, `noteTagRepository.observeAll()` and its own selected-id state, then calls `buildNoteList`. Use `distinctUntilChanged()` after the mapping. Do not issue per-note repository queries: the observed tag and link lists are already in memory.

### Notes state and filter behavior

`NotesUiState` becomes:

```
data class NotesUiState(
  val notes: List<NoteListItem> = emptyList(),         // all active notes
  val visibleNotes: List<NoteListItem> = emptyList(),  // AND-filtered notes
  val filterTags: List<Tag> = emptyList(),
  val selectedTagIds: Set<Long> = emptySet(),
  val isLoading: Boolean = true,
  val isCreating: Boolean = false,
  val pendingDelete: PendingDelete? = null,
)
```

`NotesViewModel` additions:

- `toggleTagFilter(tagId: Long)` - adds/removes one selected id; ignores ids not in `filterTags`.
- `clearTagFilters()` - clears the selection and shows all active notes.
- `createNote(...)` clears the selection before creating the note, so a new untagged note is not hidden by an active filter.
- Delete/undo keeps using `notes` (all active notes) for the pending-delete display title; only the rendered list uses `visibleNotes`.
- The selection is in ViewModel state, not the database and not `SavedStateHandle`. It survives tab switches, editor push/pop and activity recreation because the Notes `NavEntry` owns the ViewModel. A process restart recreates the ViewModel unfiltered; document this explicitly.

### Editor tag state and commands

`NoteEditorUiState` adds:

```
val tags: List<Tag> = emptyList(),
val tagInput: String = "",
val isTagBusy: Boolean = false,
val tagError: Boolean = false,
```

`NoteEditorViewModel` additions:

- On init, after a successful note load, call `noteTagRepository.tagsForNote(noteId)` and publish tags sorted by `normalizeTagName(name)`. A missing note leaves tags empty and hides the tag editor.
- `onTagInputChange(value: String)` - updates input, clears `tagError`.
- `submitTag()` - guard when `isTagBusy`, loading or missing. Trim for the blank check, then clear the input and return if blank. Otherwise set `isTagBusy`, call `getOrCreate` then `add`, merge the returned tag into the chip list deduplicated by id, sort by normalized name, clear input, and clear the error. On failure set `tagError = true`, keep the input, and leave chips unchanged.
- `removeTag(tagId: Long)` - guard when busy; set busy, call `remove`, update chips only after success, clear/set error as above.
- Serialize tag writes through a `Mutex` (or the `isTagBusy` guard plus a mutex) so rapid taps cannot create duplicate links or interleave state updates.
- `flushThen(onFlushed)` and `flush()` must wait for the tag mutex after saving title/body, so pressing back immediately after adding a tag does not cancel the write. The tag section is disabled while `isTagBusy`.
- Tag writes never call `NoteRepository.update`, so `updatedAt`/`indexState` are unchanged. A blank body remains `NOT_INDEXED`; tag edits are independent.

### UI and navigation

- `NoteEditorScreen`: add a `TagEditorSection` directly below the top bar and above the title/body/preview content, visible in edit and preview modes when the note is loaded. It shows a localized `Tags` label, existing tags as removable `InputChip`s in a horizontally scrollable `LazyRow`, and an `OutlinedTextField` + add `IconButton`. Submitting via the add button or IME Done calls `submitTag()`; when `tagError` is true, show `tag_update_error` below the input. The field uses the existing editor `Scaffold` safeDrawing insets; no second IME inset.
- `NotesScreen`: when `filterTags` is non-empty, render a horizontally scrollable `TagFilterRow` above the list content. Use Material 3 `FilterChip`, `selected = tag.id in selectedTagIds`, an explicit check icon when selected (selection is not color-only), and explicit colors: selected `primaryContainer`/`onPrimaryContainer`, unselected `surfaceContainerHigh`/`onSurfaceVariant`. Long labels are single-line with ellipsis; the full name remains the semantics label.
- Empty-state precedence: `isLoading` -> spinner; `notes.isEmpty()` -> existing no-notes empty state (add the missing `notes_empty_title` test tag); `notes` non-empty and `visibleNotes.isEmpty()` -> new filtered-empty state with `Clear filters`; otherwise the list.
- The filter row remains visible in the filtered-empty state so the user can change or clear the selection. The FAB stays available.
- `NoteCard` receives `NoteListItem` and shows up to three display-only tag labels plus a `+N` label when more remain. Card chips use the DESIGN.md tag-chip token (`surfaceContainerHigh` fill, `onSurfaceVariant` text, `heightIn(min = 32.dp)` rather than a fixed height so font scaling does not clip, single-line ellipsis), are not clickable, and do not filter. The full note tag set is visible in the editor.
- Keep the existing `nestedScroll(scrollBehavior.nestedScrollConnection)` wiring on the `LazyColumn`; the filter row is static above it. When wrapping the list and filter row in a `Column`, apply the `Scaffold` `innerPadding` plus `consumeWindowInsets(innerPadding)` once on that column and give the `LazyColumn` only horizontal/bottom content padding, so the top inset is not applied twice.
- New string keys: `tags_label`, `tag_add_hint`, `tag_add`, `tag_remove` (`%1$s`), `tag_update_error`, `notes_no_matches_title`, `notes_no_matches_body`, `notes_clear_filters` and `notes_more_tags` (`+%1$d`). Add them to both `values/` and `values-es/`.
- `NotesRoute`/`NoteEditorRoute` pass the new callbacks; screens stay stateless.
- No new route. Filter state lives in `feature/notes`; opening the editor pushes `NoteEditor(noteId)` on the Notes back stack and back restores the same filtered list.

### Hilt and ViewModel wiring

- Extend `feature/notes/NotesEntryPoint` to expose `TagRepository` and `NoteTagRepository` in addition to `NoteRepository`; read them once in `Navigation.kt` with `EntryPointAccessors.fromApplication`.
- Pass all three repositories into `NotesViewModel.Factory` and `NoteEditorViewModel.Factory`; keep the Nav3 basic factory variant and the existing per-entry ViewModel scoping. Do not add `hilt-navigation-compose`, Navigation 2, or a `SavedStateHandle` requirement.
- Extend the debug `app/src/debug/.../notes/NotesTestEntryPoint` with the same two repositories. Instrumented tests can then seed tags and relations and clean them.

### Compose test and screenshot plan

- **Instrumented `TagManagementTest`** (new, `app/src/androidTest/.../notes/`), with `@Before`/`@After` calling a new `clearLibrary()` helper that purges notes and deletes every tag:
  - `addsAndRemovesATag` - create a note through the UI, open it, add `Work`, assert one editor chip; go back and assert the card chip and filter chip; reopen, remove via the localized content description, go back, assert the card chip is gone and the filter row is gone when no other note uses `Work`.
  - `addingSameTagInDifferentCaseKeepsOneChip` - add `Work`, then `work`, assert exactly one chip and one tag row through the test entry point.
  - `filtersByOneAndTwoTags` - seed A (`Work`), B (`Work`, `Urgent`), C (`Personal`); select `Work` -> A+B; add `Urgent` -> only B; assert intersection explicitly.
  - `filteredEmptyStateClears` - select `Work` + `Personal` -> filtered-empty title and `Clear filters`; clear -> all three notes.
  - `filterStateSurvivesNavigationAndRecreation` - select `Work` + `Urgent`, visit Transform and back, recreate the activity, assert both chips remain selected and only B is shown.
- **JVM `NoteListBuilderTest`** (new) - one tag, two tags with intersection, empty selection, unused tags hidden, orphan links ignored, stale selection pruned, order preserved, item tags sorted.
- **JVM `NotesViewModelTest`** - extend with filter toggle/clear, one/two-tag intersection through the ViewModel, stale-selection pruning, tags-in-use list, and `createNote` clearing filters.
- **JVM `NoteEditorViewModelTest`** - extend with tag load, trimmed/case-insensitive add, duplicate add, blank input, remove without deleting the tag, error keeps input, and `flushThen` waiting for a pending tag write.
- **JVM `TagRepositoryTest` / `NoteTagRepositoryTest`** - extend with `observeAll()` initial/updated emissions and ordering; keep the existing case-insensitive `getOrCreate` test as the repository-level proof.
- **Cleanup and existing suites** - add `clearLibrary()` in `app/src/androidTest/.../notes/NotesTestEntryPoint.kt`; update `AppNavigationTest` and `NoteEditorCrudTest` to call it. Keep `AppNavigationTest`'s seven navigation cases green.
- **Screenshot previews** - update `NotesScreenshotTest` to use `NoteListItem` fixtures with tags; add filtered-selected (two chips) and filtered-empty states; keep populated light/dark, no-notes empty, 320 dp/1.3x and editor light/dark/preview. Add an editor preview with tag chips. Update `AppShellScreenshotTest` and every `NotesScreen`/`NoteEditorScreen` call site with the new no-op callbacks. Generate references and commit them.

### Stable test tags

Use these tags so UI tests do not depend on layout details:

- Notes/list: `notes_screen`, `notes_new_note`, `notes_empty_title`, `note_card`, `note_delete`, `note_card_tag`, `note_card_more_tags`
- Filters: `tag_filter_row`, `tag_filter_chip`, `notes_no_matches_title`, `notes_clear_filters`
- Editor/tags: `note_editor_screen`, `note_editor_title`, `note_editor_body`, `note_editor_tags`, `note_tag_input`, `note_tag_add`, `note_tag_chip`
- Removal uses the localized content description `Remove tag <name>` (string resource with the tag name), not a dynamic per-id tag.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/repository/TagRepository.kt` - modify; add `observeAll(): Flow<List<Tag>>` with KDoc.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/NoteTagRepository.kt` - modify; add `observeAll(): Flow<List<NoteTag>>` with KDoc.
- `app/src/main/kotlin/com/thoughts/app/data/repository/TagRepositoryImpl.kt` - modify; revision `StateFlow`, bump after successful writes, normalized-name order.
- `app/src/main/kotlin/com/thoughts/app/data/repository/NoteTagRepositoryImpl.kt` - modify; revision `StateFlow`, bump after actual link add/remove/delete, stable ordering.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteListBuilder.kt` - create; pure `NoteListItem`, `NoteListContent` and `buildNoteList` with AND semantics.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesUiState.kt` - modify; list items, visible/filtered list, filter tags, selected ids.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesViewModel.kt` - modify; combine observation flows, filter commands, clear-on-create, factories.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesEntryPoint.kt` - modify; expose tag repositories.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorUiState.kt` - modify; tags, input, busy, error.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorViewModel.kt` - modify; tag load/add/remove, mutex, flush wait, factory.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt` - modify; filter row, filtered-empty state, list item rendering, `notes_empty_title` tag.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteCard.kt` - modify; `NoteListItem`, display-only tag labels and `+N`.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/TagFilterRow.kt` - create; lazy filter chips with explicit DESIGN.md colors and selected check.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/TagLabel.kt` - create; shared display-only tag pill for cards (and any non-interactive tag display).
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteEditorScreen.kt` - modify; tag editor section, callbacks.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NoteEditorRoute.kt`, `NotesRoute.kt` - modify; pass tag callbacks.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - modify; obtain tag repositories, pass to factories.
- `app/src/debug/kotlin/com/thoughts/app/notes/NotesTestEntryPoint.kt` - modify; expose tag repositories.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - modify; the exact keys listed under UI and navigation.
- `app/src/main/res/drawable/ic_close.xml`, `ic_check.xml` - create; no icon-library dependency.
- `app/src/test/kotlin/com/thoughts/app/data/TagRepositoryTest.kt`, `NoteTagRepositoryTest.kt` - modify; `observeAll()` coverage.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/NoteListBuilderTest.kt` - create; one/two-tag intersection and edge cases.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/FakeTagRepository.kt`, `FakeNoteTagRepository.kt` - create; in-memory observation and tag operations for ViewModel tests.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/NotesViewModelTest.kt`, `NoteEditorViewModelTest.kt` - modify; tag/filter tests.
- `app/src/androidTest/kotlin/com/thoughts/app/notes/NotesTestEntryPoint.kt` - modify; `clearLibrary()` and tag helpers.
- `app/src/androidTest/kotlin/com/thoughts/app/notes/TagManagementTest.kt` - create; add/remove, case-insensitivity, filtering, empty state, navigation/recreation.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt`, `notes/NoteEditorCrudTest.kt` - modify; use `clearLibrary()`.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/NotesScreenshotTest.kt` - modify; tag fixtures, filter states and no-op tag/filter callbacks.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` - modify; pass the new no-op `NotesScreen` filter callbacks.
- `app/src/screenshotTestDefaultDebug/reference/` - generated; commit changed/new references.
- `ARCHITECTURE.md` - update; tag observation surfaces, filter state ownership, AND semantics, editor tag write/flush.
- `docs/domain-model.md` - update; record that multi-tag filtering is AND over active notes.
- `docs/technical-discovery.md` - update; tag observation revisions, in-memory filtering, no new schema/index.
- `docs/risks-and-open-questions.md` - update; cross-repository staleness, orphan tags, session-scoped filters, tag-write flush.
- `PROGRESS.md`, `feature_list.json` - update by implementer/validator; status and evidence only.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/objectbox-models/default.json`, `AndroidManifest.xml`, backup rules, `init.sh` - expected **no change**. If a dependency is unavoidable, record why; do not add an icon or Markdown library.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` - Tag Chip, Note Card, Top App Bar and Search (tag filters below the app bar), Empty and Error States, Layout, Accessibility Baseline.
- Screens or states affected: Notes list (loading, no notes, populated, filtered, filtered-empty), note card (with/without tags, many tags), filter row (unselected/selected, long names, 320 dp, 1.3x), editor (with/without tags, tag input busy/error, edit/preview), tag chips in light and dark themes.
- Token rules: emerald `primaryContainer`/`onPrimaryContainer` for selected filters; `surfaceContainerHigh`/`onSurfaceVariant` for unselected and display-only tag chips. Never use the AI tertiary accent for tags. Selected filter state includes a check icon, not color alone.
- Size/accessibility: 32 dp visual chip height; interactive filter/editor chips keep at least a 48 dp touch target. Long names ellipsize; the full name remains available to accessibility. Do not introduce fixed-height text containers or fake counts.
- New design artifact required: no; the tag-chip and filter behavior are already defined in `DESIGN.md`. The only deliberate additions are the filtered-empty copy and the card `+N` overflow label.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - this feature establishes tag/relation observation, the pure list builder and AND filter rule, filter ownership in `NotesViewModel`, and the editor tag write/flush policy.
- `docs/domain-model.md`: update - add the durable rule that multiple tag filters use AND over active notes, and that tag changes do not alter `Note.updatedAt`.
- `docs/technical-discovery.md`: update - record the per-repository revision flows, in-memory intersection filtering, no new schema/index, and tag test coverage.
- `docs/risks-and-open-questions.md`: update - resolve the tag-filtering UX question; record cross-repository staleness, orphan tags, session-scoped filters and tag-write flush.
- `DESIGN.md`: not needed - tag-chip colors/heights, filter placement, selection state and empty states are already defined; no token change.
- `CONTEXT.md`, `docs/build-brief.md`: not needed - "Tag" and the product scope are unchanged.
- `AGENTS.md`: not needed - startup path, commands and repo-wide workflow are unchanged.
- `CONSTRAINTS.md`: not needed - it does not exist and no new durable MUST/MUST NOT rule belongs there; the architecture and domain rules above cover this slice.
- `PROGRESS.md`, `feature_list.json`: implementer/validator update with evidence, not by the planner.

## Risks And Mitigations

- **Cross-repository observation staleness.** Note purge removes links inside `NoteRepositoryImpl` without notifying `NoteTagRepositoryImpl`. Mitigation: build the list only from active notes plus known tags, so stale links are invisible; document the behavior and keep every write behind the singleton repositories. If another writer appears, move to a shared invalidation channel or `Query.subscribe()`.
- **Partial tag write.** `getOrCreate` can succeed before `add` fails, leaving an unused tag. Mitigation: treat orphan tags as harmless and hidden; the next submission reuses the row. Do not add a cross-repository transaction in this slice.
- **Losing a just-added tag on back.** Tag writes are asynchronous. Mitigation: one tag mutex plus `flushThen`/`flush` waiting for it; unit-test the flush wait. Disable the tag controls while busy.
- **Filter state after process death.** Filters are ViewModel state, not persisted. Mitigation: document the limitation; activity recreation and tab/editor navigation are explicitly covered by tests. Do not add `SavedStateHandle` or DataStore for this slice.
- **Stale filter selection.** A selected tag can stop being used. Mitigation: the pure builder intersects the selection with tags in use and publishes the effective selection; add a unit test that a removed tag does not reappear.
- **Case-folding mistakes.** Normalizing in the UI with the device locale would split tags. Mitigation: always call the repository `getOrCreate`/`findByName`; reuse `normalizeTagName` (trim + locale-independent `lowercase`); filter by id.
- **Filtering cost.** Up to 2,000 notes and 10,000 links are mapped on each emission. Mitigation: one O(n+m) in-memory pass, no per-note repository queries, `distinctUntilChanged()`, stable keys/content types; do not add derivedStateOf over the collection.
- **Compose list churn.** Changing `NotesUiState.notes` to `List<NoteListItem>` touches previews and tests. Mitigation: update every call site in the same change; do not keep both old and new shapes.
- **Test data leakage.** The current cleanup keeps tag rows. Mitigation: add `clearLibrary()` that purges notes then deletes all tags, and use it in every notes instrumented suite.
- **Scope creep.** Do not add search, global tag management, rename/delete UI, folder hierarchy, AI tagging, or process-death filter persistence.

## Implementation Plan

1. Load the required skills; run `./init.sh` from Git Bash and confirm the green baseline.
2. Add `observeAll()` to the tag repositories with revision flows and extend the JVM repository tests. Run `bash scripts/gw.sh :app:testDebugUnitTest`.
3. Add `NoteListBuilder` and its unit tests for one/two-tag intersection, unused tags, orphan links and stale selection.
4. Extend `NotesUiState`/`NotesViewModel` and `NoteEditorUiState`/`NoteEditorViewModel`, add test fakes, and cover filter commands plus tag add/remove/flush with JVM tests.
5. Implement `TagFilterRow`, `TagLabel`, the card tag chips, the Notes filtered-empty state, and the editor `TagEditorSection`.
6. Wire the tag repositories through `NotesEntryPoint`, `Navigation.kt`, the factories and the debug test entry point.
7. Add English/Spanish strings and `ic_close`/`ic_check`; update cleanup and add `TagManagementTest`; keep `AppNavigationTest` and `NoteEditorCrudTest` green.
8. Update screenshot previews, generate references, and run the screenshot comparison.
9. Run the full verification chain, capture evidence, and update `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json`.

## Implementation Tasks

- [x] Run `./init.sh` and record the green baseline.
- [x] Add `TagRepository.observeAll()` and `NoteTagRepository.observeAll()` with revision flows and JVM coverage.
- [x] Add the pure `buildNoteList`/`NoteListItem` model with AND filtering tests.
- [x] Extend `NotesViewModel` with tag observation, filter toggle/clear, stale-selection pruning and clear-on-create; update tests/fakes.
- [x] Extend `NoteEditorViewModel` with tag load/add/remove, case-insensitive resolution, duplicate/blank handling, error state and flush waiting; update tests/fakes.
- [x] Implement the editor tag section, card tag labels, filter row and filtered-empty state with the documented tokens and test tags.
- [x] Wire tag repositories through the Hilt entry point, Nav3 factories and the debug test entry point.
- [x] Add EN/ES strings, `ic_close`/`ic_check`, and `clearLibrary()` cleanup; keep existing notes tests green.
- [x] Add `TagManagementTest` covering add/remove, case-insensitivity, one/two-tag filtering, filtered-empty, navigation and recreation.
- [x] Add/update screenshot previews and commit regenerated references.
- [x] Run unit, connected, screenshot and lint verification; capture evidence.
- [x] Update durable docs, `PROGRESS.md` and `feature_list.json` (status/evidence only by implementer/validator).

## Verification Plan

Use Git Bash (`C:\Program Files\Git\bin\bash.exe`) for every Gradle command. Redirect output to a file and inspect the file; never pipe `gradlew` through PowerShell. Run from the repository root and set `ANDROID_SERIAL=emulator-5554` for device work. Give every Gradle call a 600 s timeout.

- **Baseline:** `./init.sh` exits `0` and prints "Baseline verification passed."; it must remain `gradlew --version` + `assembleDebug` and must not start an emulator or long-running process.
  ```bash
  bash ./init.sh > /tmp/thoughts-tags-init.log 2>&1; code=$?; tail -n 80 /tmp/thoughts-tags-init.log; exit $code
  ```
- **JVM tests:** `bash scripts/gw.sh :app:testDebugUnitTest` exits `0`. Expected suites include `NoteListBuilderTest`, extended `NotesViewModelTest`, `NoteEditorViewModelTest`, `TagRepositoryTest` and `NoteTagRepositoryTest`.
  ```bash
  bash scripts/gw.sh :app:testDebugUnitTest > /tmp/thoughts-tags-unit.log 2>&1; code=$?; tail -n 200 /tmp/thoughts-tags-unit.log; exit $code
  ```
- **Compose UI (required for all three verification items):** with `emulator-5554` online and no wipe/reconfiguration:
  ```bash
  adb -s emulator-5554 get-state
  export ANDROID_SERIAL=emulator-5554
  bash scripts/gw.sh :app:connectedDebugAndroidTest > /tmp/thoughts-tags-connected.log 2>&1; code=$?; tail -n 240 /tmp/thoughts-tags-connected.log; exit $code
  ```
  Expected: `AppNavigationTest` 7 cases, `NoteEditorCrudTest` 3 cases and the new `TagManagementTest` cases report `failures=0`. At minimum:
  - `addsAndRemovesATag` proves a UI add and a UI remove.
  - `addingSameTagInDifferentCaseKeepsOneChip` plus `TagRepositoryTest.getOrCreateIsCaseInsensitive` proves case-insensitive resolution.
  - `filtersByOneAndTwoTags` proves one-tag membership and two-tag intersection; `NoteListBuilderTest` proves the same rule without the UI.
- **Screenshot suite:** generate and compare references:
  ```bash
  bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-tags-screenshot-update.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-tags-screenshot-update.log; exit $code
  bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite > /tmp/thoughts-tags-screenshot-test.log 2>&1; code=$?; tail -n 200 /tmp/thoughts-tags-screenshot-test.log; exit $code
  ```
  Expected: references for populated notes with tags, two selected filters, filtered-empty, editor with tags, plus the existing light/dark and 320 dp/1.3x states; comparison passes.
- **Lint:** `bash scripts/gw.sh :app:lintDebug` exits `0` with no new errors (existing known warnings may remain).
  ```bash
  bash scripts/gw.sh :app:lintDebug > /tmp/thoughts-tags-lint.log 2>&1; code=$?; tail -n 160 /tmp/thoughts-tags-lint.log; exit $code
  ```
- **Manual visual check (only if a device artifact is useful):** capture the editor tag section, a card with chips and the filter row under `docs/artifacts/tag-management-and-filtering/`. Use the existing emulator without wipe, `pm clear`, locale change, font-scale change, or AVD reconfiguration. Do not use manual taps instead of the required Compose tests.
- No persistent E2E framework exists (no UI Automator/Appium, and `init.sh` must stay non-blocking). The Compose instrumented tests plus the screenshot suite are the strongest available coverage; do not add a new E2E framework for this slice.

## Evidence To Capture

- `./init.sh` exit status and the "Baseline verification passed." line.
- `:app:testDebugUnitTest` result lines and the new/converted test names for `NoteListBuilderTest`, `NotesViewModelTest`, `NoteEditorViewModelTest`, `TagRepositoryTest` and `NoteTagRepositoryTest`.
- `:app:connectedDebugAndroidTest` XML counts for `AppNavigationTest`, `NoteEditorCrudTest` and `TagManagementTest`, with the specific add/remove, case-insensitive, one/two-tag and filtered-empty case names.
- Screenshot comparison output and the committed reference paths under `app/src/screenshotTestDefaultDebug/reference/`.
- Lint result (0 errors; list any new warnings).
- `feature_list.json` evidence entries and the `PROGRESS.md` session log, including any deviation from this spec.
- Confirmation that no schema, dependency, permission, network, backup or `init.sh` change was introduced.

## Validator Checklist

- [ ] Implementer and validator loaded `testing-setup`, `jetpack-compose-performance`, `edge-to-edge` and `navigation-3`.
- [ ] Scope stays inside tag add/remove, tag display and tag filtering: no global tag manager, rename/delete UI, search, AI, export/import, folders, rich text, or new route.
- [ ] Existing `Tag`, `NoteTag`, `TagRepository`, `NoteTagRepository`, entities and mappers are reused; no second database/DAO and no ObjectBox schema/index change.
- [ ] The editor uses `TagRepository.getOrCreate` as the only user-facing tag creation path; tag identity is case-insensitive through `normalizeTagName`, and the display name keeps the first spelling. Test seeding may use the repository CRUD surface.
- [ ] Adding and removing a tag updates `NoteTag` only; `Note.updatedAt`/`indexState`/list order are unchanged; removing the last link keeps the tag row.
- [ ] The editor tag section supports add, remove, blank/duplicate handling, busy/error states, and waits for an in-flight tag write on back/`ON_STOP`.
- [ ] Notes show tag chips on cards; the filter row offers only tags used by active notes; filtering is AND/intersection over tag ids; unused selections are pruned; the filtered-empty state and clear action work.
- [ ] Filter state survives tab switches, editor push/pop and activity recreation, and is documented as process-death-scoped.
- [ ] `NoteListBuilderTest` and `NotesViewModelTest` prove one-tag and two-tag intersection independently of the UI; `TagManagementTest` proves it through Compose.
- [ ] English and Spanish copy exists for all new strings; Spanish is a real translation; no new icon/Markdown library.
- [ ] `clearLibrary()` removes notes and tags; `AppNavigationTest` and `NoteEditorCrudTest` remain green; `TagManagementTest` and screenshots pass on `emulator-5554`.
- [ ] Touch targets, long-name ellipsis, selected-state semantics and edge-to-edge/IME behavior match `DESIGN.md` and the selected skills.
- [ ] No new permission, network call, backup change, telemetry dependency, schema change, or emulator wipe/reconfiguration.
- [ ] `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json` reflect the implemented behavior, decisions and evidence.
- [ ] `feature_list.json` was not advanced to `passing`/`accepted` without the required evidence.

## Implementation Notes (as built)

- `observeAll()` revision behavior: both repositories own a `MutableStateFlow<Long>` counter bumped
  only after a write that changes rows (`TagRepositoryImpl.create/getOrCreate(created)/update/delete`;
  `NoteTagRepositoryImpl.add(created)/remove(found)/deleteForNote(non-empty)`). Each emission runs a
  fresh query (`flatMapConcat` + `flow { emit(query) }`) on the IO dispatcher, followed by
  `distinctUntilChanged()`; tags are ordered by `normalizedName`, links by `noteId` then `tagId`. No
  ObjectBox reactive query, entity, index or schema change was needed. A note purge still deletes
  links without bumping the link revision; `buildNoteList()` ignores links to missing notes/tags, so
  no visible state depends on that snapshot.
- Final state: `NotesUiState(notes, visibleNotes, filterTags, selectedTagIds, isLoading, isCreating,
  pendingDelete)`; `NoteEditorUiState(tags, tagInput, isTagBusy, tagError, ...)`.
  `NotesViewModel` publishes the builder's `effectiveSelectedTagIds` and also writes it back to the
  source `selectedTagIds` flow, so a tag that stops being used is pruned permanently instead of
  reappearing on the next emission.
- Flush ordering: `flush()`/`flushThen()` cancel the debounce, `saveNow()` under `saveMutex`, then
  `tagMutex.withLock { }` before calling `onFlushed()`. Tag writes run under `tagMutex`; the tag
  controls are disabled while `isTagBusy`.
- Composition deviations: none of substance. `TagFilterRow` uses `FilterChip` with an explicit check
  icon and `widthIn(max = 200.dp)` + single-line ellipsis; `NoteCard` uses a non-lazy `Row` of up to
  three `TagLabel`s plus `+N`; the editor adds `TagEditorSection` between the top bar and the content
  in both edit and preview modes. Screenshot set: 11 Notes previews (including new
  `NotesFilteredTwoTagsPreview`, `NotesFilteredEmptyPreview`, `EditorWithTagsPreview`) and 5 shell
  previews, all green. No manual device artifact was captured because the spec made it optional and
  the references plus instrumented tests cover the behavior.
- Verification: unit 14 suites / 85 tests / 0 failures; connected 15 tests / 0 failures
  (`AppNavigationTest` 7, `NoteEditorCrudTest` 3, `TagManagementTest` 5) on `emulator-5554` API 37;
  screenshot comparison 16/16; lint exit 0 with the 11 known warnings and 0 errors; `./init.sh`
  printed "Baseline verification passed.".
- No change to `app/objectbox-models/default.json`, `app/build.gradle.kts`,
  `gradle/libs.versions.toml`, `AndroidManifest.xml`, backup rules or `init.sh`; no new dependency,
  permission or network surface.
