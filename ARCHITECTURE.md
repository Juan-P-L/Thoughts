# Architecture

Thoughts is a single-module, offline-first Android app. This document records the boundaries that
later features must respect. Product behavior lives in `docs/` and `CONTEXT.md`; this file only
covers structure and build.

## Module Shape

- One Gradle module: `:app` (`namespace` and `applicationId` are `com.thoughts.app`).
- Do not split into `:core:*` modules until a feature proves the need. Cross-package boundaries are
  enforced by convention, not by the build.

## Package Boundaries

Source root: `app/src/main/kotlin/com/thoughts/app/`.

| Package | Responsibility |
| --- | --- |
| `ui/` | Compose screens, theme, and stateless UI building blocks. |
| `data/` | ObjectBox entities (`data/objectbox/entity`), mappers (`data/objectbox/mapper`), repository implementations (`data/repository`), backup archive adapter (`data/backup`), Hilt modules (`data/di`), and DataStore preferences. |
| `domain/` | Pure Kotlin models, enums, use cases, repository interfaces, and scheduling ports, including the stream-based backup boundary (`domain/backup`), the reindex port (`domain/index`), and the model-pack HTTP port (`domain/download`). No ObjectBox, Android, Hilt, or AI runtime types. |
| `ai/` | LiteRT-LM engine, MediaPipe embedder, prompting, chunking, indexing, retrieval, and the model-pack download engine (`ai/download`). The chunk-stage indexer lives in `ai/indexing`; `ai/di/IndexingModule` owns its Hilt graph and `ai/di/ModelDownloadModule` owns the lazy download graph. |
| `feature/` | Feature-scoped ViewModels and UI-state holders, grouped per surface (`notes`, `ai`, `settings`). |

Dependency direction: `ui` -> `feature` -> `domain` <- `data` / `ai`. `domain` must not depend on
`data`, `ai`, or the Android framework. `ui` never talks to ObjectBox, LiteRT-LM, or MediaPipe
directly.

## Navigation Shell

- `NavigationKeys.kt` (root package) owns every route key: top-level `Notes`, `Transform`, `AskAi`
  and nested `Settings` as `@Serializable data object`s, plus the parameterized
  `NoteEditor(val noteId: Long)` and `TransformPrompt(val sourceNoteIds: List<Long>, val presetId: String)`
  as `@Serializable data class`es, all implementing `NavKey`.
- `Navigation.kt` hosts `ThoughtsApp()`, `rememberAppNavigationState()` and `AppNavigator`.
  - One `rememberNavBackStack(route)` exists per top-level route; nested destinations are pushed on
    the back stack of the destination that owns them.
  - The selected top-level route is persisted as a saveable index, not as a `NavKey` (the keys are
    not bundle-saveable on their own).
  - Entries are produced with `rememberDecoratedNavEntries` decorated by
    `rememberSaveableStateHolderNavEntryDecorator` and `rememberViewModelStoreNavEntryDecorator`, so
    each destination keeps saveable state and ViewModels across tab switches, rotation and process
    death.
  - Visible entries are the start route plus the selected route ("exit through home"): back pops a
    nested entry, back on Transform/Ask AI selects Notes, and back on the Notes root does nothing so
    the system exits the app. `NavDisplay(onBack = ...)` owns the back dispatch.
- `ui/shell/AppBottomBar.kt` is the only bottom-navigation surface and contains exactly `Notes`,
  `Transform` and `Ask AI`, in that order. Settings is never a bottom-bar item; it is pushed from the
  Notes top app bar. Icons are local vector drawables, not an icon library. The bar is hidden while
  the visible route is `NoteEditor(noteId)` and returns when the editor pops; Settings keeps it.
- Insets: the root `Scaffold` uses `contentWindowInsets = WindowInsets(0.dp)` and its bottom bar owns
  the navigation-bar inset; every destination screen owns its own `Scaffold` and top app bar, which
  handles the status-bar inset. Do not add a second bottom inset or wrap the shell in
  `safeDrawingInsetsPadding`. `MainActivity` sets `window.isNavigationBarContrastEnforced = false`
  after `enableEdgeToEdge()`.
- Screens stay in `ui/<area>/*Screen.kt`. Notes and Transform pair stateless screens with stateful
  `*Route` wrappers and ViewModels in `feature/notes` and `feature/transform` (see below).

## Notes Feature

- `ui/notes/NotesRoute` and `ui/notes/NoteEditorRoute` are the only stateful wrappers. The screens
  (`NotesScreen`, `NoteEditorScreen`, `NoteCard`, `MarkdownPreview`) stay stateless so previews and
  Compose tests can render them with fixed state.
- ViewModels live in `feature/notes` and are created with the Navigation 3 basic factory recipe,
  because the shell intentionally does not depend on `hilt-navigation-compose`.
  `NotesEntryPoint` is a Hilt `@EntryPoint` exposing `NoteRepository`, `TagRepository`,
  `NoteTagRepository` and `BackupRepository`, read with `EntryPointAccessors.fromApplication`.
  `rememberViewModelStoreNavEntryDecorator()` scopes each
  ViewModel to its `NavEntry`, so every `NoteEditor(noteId)` gets a fresh editor ViewModel.
- `NotesViewModel` combines `NoteRepository.observeActive()`, `TagRepository.observeAll()` and
  `NoteTagRepository.observeAll()` with its own selected-tag `MutableStateFlow`, then maps them
  with the session-scoped Home search query through the pure
  `feature/notes/NoteListBuilder.buildNoteList()` (O(n + m), `distinctUntilChanged()`).
  The builder owns tag display and filter semantics: card tags and filter options only come from tags
  attached to active notes, unused/orphan tags and links to missing notes or tags are ignored, and an
  item's tags are sorted by normalized name. Filtering is AND over tag ids: a note is visible only when
  it has every selected tag. The requested selection is intersected with the tags currently in use, so
  a deleted or no-longer-used tag cannot silently reappear; if pruning empties the selection the list
  shows every active note. Note order stays the repository `updatedAt` order; the builder never sorts
  by tags and tag edits never touch `Note.updatedAt`.
- Home search is lexical-only over active note titles and Markdown bodies. `NoteSearch` normalizes
  case and diacritics, requires every distinct query term to be a prefix of a title or body token
  (so typing `stre` keeps a note containing `strength` visible), boosts title terms and full-phrase
  matches, and preserves repository order for score ties. `NoteListBuilder` applies the AND tag
  filter before ranking. The query is in-memory ViewModel state; clearing it preserves tag filters,
  while creating a new note clears both query and filters. `hasSearchTerms` is token-based, so
  punctuation-only text keeps the raw query in the field and the trailing clear icon but does not
  switch the no-results copy/actions into search mode. Rescoring is synchronous per query change;
  the scale mitigation (index/cache or off-main mapping) is recorded in
  `docs/risks-and-open-questions.md`.
- The filter selection is session-scoped ViewModel state, not database or `SavedStateHandle` state. It
  survives tab switches, editor push/pop and activity recreation because the Notes `NavEntry` owns the
  ViewModel; a process restart starts unfiltered. `createNote` clears the selection before pushing the
  editor so a new untagged note is not hidden.
- `NotesViewModel` also owns the session-scoped delete window: `softDelete` immediately, restore on
  Undo, `purge` after the 5-second `UNDO_DELETE_WINDOW_MS` or on snackbar dismiss, and
  `purgeDeletedBefore(Long.MAX_VALUE)` on init to finalize rows left by a previous process. Only one
  pending delete exists at a time; there is no trash screen.
- `NotesScreen` renders a horizontally scrollable `TagFilterRow` above the list when the active notes
  use tags. Selected chips use the emerald `primaryContainer` pair plus an explicit check icon;
  unselected chips use `surfaceContainerHigh`. `NoteCard` shows up to three display-only `TagLabel`
  chips plus `+N`; the full tag set is only in the editor. Empty-state precedence is loading, no
  notes, filtered-empty with `Clear search` and/or `Clear filters`, then the list. The filter row
  stays visible in the filtered-empty state.
- `NoteEditorViewModel` autosaves after a 500 ms `AUTOSAVE_DEBOUNCE_MS` debounce. Saves are
  single-flight behind a `Mutex`; an edit that lands during a save stays `UNSAVED` and schedules
  another debounce. A save writes `updatedAt` and `IndexState.STALE` for non-blank bodies or
  `NOT_INDEXED` for blank ones. The editor flushes on top-bar back, system back (`BackHandler`) and
  `ON_STOP`. Process death can lose at most the current debounce; zero-loss autosave is not claimed.
- Editor tag writes are metadata only: `submitTag()` resolves the trimmed name through
  `TagRepository.getOrCreate()` (case-insensitive, first spelling kept), attaches it with the
  idempotent `NoteTagRepository.add()`, and merges the returned tag into the chip list by id.
  `removeTag()` deletes only the note-tag link; the tag row stays. Writes are serialized behind a
  second `Mutex` and the tag controls are disabled while busy. Blank input is ignored and cleared;
  a failed write keeps the input, sets `tagError`, and never shows an unpersisted chip. `flush()` and
  `flushThen()` wait for the tag mutex after saving title/body, so backing out immediately after
  adding a tag cannot cancel the write. Tag writes never call `NoteRepository.update()`.
- Markdown is an in-house, read-only subset: ATX headings, bold, italic, unordered/ordered lists,
  read-only checklists, links rendered as styled text, inline code and fenced code blocks. The
  formatting toolbar inserts Markdown into the body (`MarkdownEditing`); the body string stays the
  single source of truth and there is no WYSIWYG model or Markdown library dependency.
- `app/src/androidTest/.../notes/NotesTestEntryPoint` exposes the note and tag repositories to
  instrumented tests; `clearLibrary()` purges notes and deletes every tag, and the notes suites call
  it in `@Before`/`@After` so tests never share data.

## Transform Selection Feature

- `ui/transform/TransformRoute` is the stateful wrapper. `TransformScreen`, `TransformPresetRow`,
  `SelectableNoteRow` and `TransformPromptScreen` stay stateless so previews and Compose tests can
  render fixed states.
- `feature/transform/TransformSelectionViewModel` is created in `entry<Transform>` with the
  Navigation 3 basic factory and the existing `NoteRepository`, `TagRepository` and
  `NoteTagRepository`. It combines `observeActive()` and the tag/link revision flows with its own
  selection and preset flows through
  `buildNoteList(selectedTagIds = emptySet(), query = "")`. Transform therefore lists every active
  note in `updatedAt` order and never reads the Notes tab's search query or tag filters.
- Selection is a session-scoped `Set<Long>` of `Note.id`. After each emission the ViewModel
  intersects it with the listed note ids and writes the pruned set back to its source flow, so a
  note soft-deleted or purged by any writer disappears from the count and action without an extra
  query. `Select all` selects only the currently rendered notes; notes that arrive later stay
  unselected until it is tapped again. `Deselect all` clears the whole set.
- Presets are a single choice with the stable ids `summarize`, `key_insights`, `action_items`,
  `timeline` and `generate_note`; Summarize is the default. The same ids are the later
  `AiJob.presetId` values. Presets do not depend on the selected count.
- `handoff()` returns the selected ids in rendered order plus `presetId`, or `null` at zero.
  `TransformRoute` pushes the typed
  `TransformPrompt(sourceNoteIds, presetId)` route only for a non-null handoff, so a deletion race
  cannot create an empty prompt. Back pops to the Transform entry whose ViewModel is still alive,
  preserving the selection and preset; activity recreation restores the typed route arguments.
  Process death recreates the ViewModel with no selection, the same session-scoped limit as the
  Notes filters.
- The prompt route is a summary only: it shows the plural selected count and localized preset label
  and never loads notes, constructs a prompt, starts a model job, streams or saves. No AI, model,
  network or persistence code is involved in this slice.
- UI tokens: preset chips and the sticky `Transform (n)` action use the AI `tertiary`/`onTertiary`
  pair; unselected chips and the disabled action use `surfaceContainerHigh`; selected rows add a
  `primary` border plus a display-only checkbox. A row is one merged `Role.Checkbox` target with at
  least 72 dp visual height. The destination `Scaffold` keeps
  `contentWindowInsets = WindowInsets(0.dp)`, so the shell remains the single owner of the
  navigation-bar inset and the action dock sits above the shell bottom bar.
- `app/src/androidTest/.../transform/TransformSelectionTest` seeds the real repositories and covers
  select/deselect/select-all, presets, handoff plus back, the empty state, independence from the
  Notes filters and cross-writer deletion pruning. JVM `TransformSelectionViewModelTest` and
  `TransformPresetTest` cover observation, pruning, preset identity and handoff order.

## Backup Feature

- `BackupRepository` is a domain stream boundary; `ObjectBoxBackupRepository` owns a versioned
  ZIP/JSON format and reads/writes note, tag, note-tag, AI job, AI result and AI source entities.
  The fixed `backup.json` entry is schema version 1 and capped at 64 MiB when importing.
- Import validates archive structure and relationships before one ObjectBox transaction. It upserts
  by same-device IDs, keeps unrelated records, restores note/tag metadata and provenance, removes
  stale chunks/embeddings for restored notes, clears the disposable index manifest, and marks
  restored notes `NOT_INDEXED`. The next index feature can pick them up; no index worker exists yet.
  AI source title snapshots and excerpts are retained while chunk IDs are cleared.
- A fresh store starts its ObjectBox ID sequence at 1, so import reserves the sequence with
  disposable rows before writing archived IDs; same-device upserts keep their IDs and the
  placeholders are removed in the same transaction. Archived IDs are capped at 1,000,000 to bound
  that reservation work on untrusted input.
- Settings launches SAF `CreateDocument` / `OpenDocument` contracts and passes the granted URI's
  stream to the repository. No broad storage permission is used. Note, tag and note-tag observers are
  explicitly invalidated after the import transaction commits.

## Indexing (Chunk Stage)

- `domain/index/ReindexScheduler` is the scheduling port. `ai/indexing/InProcessReindexScheduler`
  implements it on a Hilt-provided `@ApplicationScope` `CoroutineScope`
  (`SupervisorJob + Dispatchers.Default`): one drain coroutine serializes passes app-wide, a
  `LinkedHashSet` coalesces duplicate queued notes, and a note scheduled again after its pass
  started is queued again for the newer edit. `schedule()` never blocks or throws.
- `ai/indexing/NoteChunker` is pure Kotlin and deterministic (`CHUNKER_VERSION = 1`). Paragraphs end
  at a blank or whitespace-only line; paragraphs over 250 words split after `.`/`!`/`?` followed by
  whitespace or at a line break; an oversized sentence splits at the word boundary before the
  250-word cap. Chunks pack whole units up to 250 words, target 150-250, and overlap the previous
  chunk by about 15% (unit boundary preferred, word boundary fallback). Every chunk has
  `startOffset..endOffset` as exact UTF-16 indices into the original `bodyMarkdown`, lowercase SHA-256
  `contentHash`, ordinals from 0, and `indexVersion = 1`. Markdown is not stripped or normalized.
- `ai/indexing/IndexNoteUseCase` owns the state machine `STALE -> INDEXING -> CHUNKED`; a blank body
  becomes `NOT_INDEXED` and deletes the note's chunks/embeddings; a failure becomes `FAILED`.
  `INDEXED` is never written here because embeddings and lexical metadata do not exist yet. Chunk
  writes go through `ChunkRepository.replaceForNote`, so old chunks and embeddings are removed and
  the replacement set is stored in one transaction.
- Every index-state write uses
  `NoteRepository.setIndexStateIfBodyUnchanged(id, expectedBodyMarkdown, state)`. It runs in one
  transaction, only for an active note, only when the body still matches, changes no content or
  `updatedAt`, bumps the note revision counter, and returns `null` otherwise. This is the
  second-writer rule: a save that lands during a pass leaves the editor's `STALE` state intact and
  the pass reports `SUPERSEDED` instead of overwriting it. The indexer writes only through
  repositories, never through `NoteEntity` directly.
- The single `IndexManifest` row records `chunkingVersion = 1` and `lastIndexedNoteAt = clock()` on
  a successful chunk write. Existing `embeddingModelId`, `lexicalScorerVersion`,
  `hnswIndexVersion`, and `lastFullIndexAt` are preserved; the defaults `""`, `0`, `0`, and `null`
  explicitly mean embeddings/lexical metadata are not built yet.
- The editor calls `ReindexScheduler.schedule(noteId)` once after each successful changed save,
  including a blank-body save; no-op flushes and failed saves do not schedule. Nothing starts
  indexing at app startup, and there is no recovery sweep yet.
- WorkManager is deliberately not used for chunking: this stage is cheap, bounded, model-free text
  processing, so deterministic in-process passes keep save-to-chunk behavior testable. The port is
  the seam for `embedding-pipeline`, which owns WorkManager (model loading, constraints, retries,
  cancellation) and must consume `CHUNKED` notes, set `INDEXING`, add embeddings/lexical metadata,
  and only then set `INDEXED`. `ReindexScheduler` lets that feature either enqueue a combined worker
  or keep chunking in-process and enqueue the embedding pass.

## Model Pack Download

- `domain/download/ModelPackHttpClient` is the HTTP port: one HTTPS GET with an optional
  `rangeStart` and a streaming `Flow<ByteArray>` body. `ai/download/HttpUrlConnectionModelPackHttpClient`
  is the production adapter (`HttpURLConnection`, identity encoding, 15 s connect / 30 s read
  timeouts, 64 KiB chunks, `Range: bytes=<n>-` only when resuming, redirects through the platform,
  connection disconnected when the body flow finishes or is cancelled, HTTPS enforced before
  connecting). No third-party HTTP client or MockWebServer dependency is added.
- `ai/download/ContentRange` is pure: it builds `Range` headers, parses byte and unsatisfied
  `Content-Range` values, and classifies transient (`408`, `429`, `5xx`) versus fatal client errors.
- `ai/download/ModelPackFileStore` / `FileModelPackFileStore` own the app-private models directory:
  `getExternalFilesDir("models")` with an internal `filesDir/models` fallback, created lazily on the
  first download/verify, never at startup. Final path `models/<fileName>`, partial
  `models/<fileName>.part`; file names must be a single `[A-Za-z0-9._-]+` segment and cannot contain
  `..`, `/`, or `\`. Operations are size, usable space, append, truncate, delete, streaming SHA-256
  (64 KiB buffer, lowercase hex), and atomic install (fsync, replace the final only after
  verification, rename, copy-through-`final.tmp` fallback).
- `ai/download/ModelPackDownloader` is an injectable `@Singleton` with an injectable
  `List<PinnedModelPack>`, HTTP client, file store, `ModelPackRepository`, `clock`, and
  `RetryPolicy` (3 attempts, 1 s/2x backoff, 8 s cap). `status` is a conflated `StateFlow`;
  `events` is a 64-slot `SharedFlow` of every transition and progress update. An internal `Mutex`
  serializes sessions. The on-disk partial is the resume source of truth; no progress column exists.
- State mapping: `DOWNLOADING` at session start, `VERIFYING` before hashing, `INSTALLED` plus
  `installedAt` after atomic install; `CORRUPT` (partial deleted) for size/SHA mismatch, overshoot,
  or server-total disagreement; `FAILED` (partial kept) for exhausted transient retries or a fatal
  HTTP error; cancellation persists `ABSENT` unless a valid installed file still exists. A blocked
  preflight leaves the persisted row unchanged, sends no request, and writes no body bytes; an
  invalid manifest also leaves the row unchanged and makes no network call. Pre-preflight
  housekeeping can still delete stale local files (an oversized partial or an unverified leftover
  final), and the models directory is created lazily. The persisted `ModelPack` row keeps the pinned
  metadata and state only.
- `PinnedModelPacks.PRODUCTION` is the single production manifest constant, one entry per role. Both
  entries are fully pinned to the public GitHub Release `model-packs-v1` in
  `Juan-P-L/Thoughts-model-packs`: the LLM pack is `gemma3-1b-it-int4.litertlm` (`LITERTLM`,
  584,417,280 bytes) and the embedding pack is `embeddinggemma-300M_seq512_mixed-precision.tflite`
  (`TFLITE`, 179,132,472 bytes), each with its lowercase SHA-256. The release assets are immutable for
  these pins; changing a pin requires a new release tag plus a fresh size/SHA-256 verification. Blank
  pins remain only a synthetic test shape. Validation is fail-closed and rejects partial pins,
  non-HTTPS URLs, non-lowercase-64-hex digests, non-positive sizes, blank versions, and unsafe file
  names. No remote manifest fetch, update check, or version negotiation exists.
- `ModelPackFormat` keeps `LITERTLM` and `TASK` and adds `TFLITE`. Enums are persisted by name in a
  string column, so `TASK` rows stay readable and no schema change is needed.
- `model-packs/NOTICE.txt` ships the verbatim Gemma notice and `model-packs/GEMMA_TERMS.md` the terms;
  models and notices are not packaged in the APK. `ai-readiness-states` must show license acceptance
  plus a notice/link before the first download; this slice adds no license UI.
- The engine is not injected at startup and no UI calls it. `ai-readiness-states` owns the setup UI,
  progress presentation, retry action, license acceptance, and readiness state machine. The later
  model loader must trust an `INSTALLED` row written by this engine or call `verifyInstalled(role)`;
  it must never load a mismatched file.
- `HttpURLConnectionModelPackHttpClient` is not exercised by the default unit suite;
  `FakeModelPackHttpClient` is the deterministic seam for progress, resume, retry, and corruption
  cases. The opt-in `RealModelPackDownloadTest` is the only test that opens a socket.

## Persistence Layer

- `domain/model/` holds pure-Kotlin `data class` models and enums: `Note`, `Tag`, `NoteTag`,
  `Chunk`, `Embedding`, `AiJob`, `AiResult`, `AiSource`, `ModelPack`, `IndexManifest`,
  `PinnedModelPack`, and the `ModelPackDownloadStatus`/`ModelPackDownloadFailure` types, plus the
  `NoteOrigin`, `IndexState`, `AiAction`, `AiScope`, `AiJobState`, `ModelPackRole`,
  `ModelPackRuntime`, `ModelPackFormat` and `ModelPackState` enums. Timestamps are UTC epoch
  milliseconds (`Long`). `domain/repository/` holds the suspending CRUD interfaces and
  `TagNameConflictException`; `domain/download/` holds the HTTP port. The download slice adds no
  entity, column, index, query, or Flow, so `app/objectbox-models/default.json` is unchanged.
- `data/objectbox/entity/` holds the ten `@Entity` classes. They mirror the domain fields and are the
  only place ObjectBox annotations appear:
  - `NoteEntity`, `TagEntity`, `NoteTagEntity`, `ChunkEntity`, `EmbeddingEntity`, `AiJobEntity`,
    `AiResultEntity`, `AiSourceEntity`, `ModelPackEntity`, `IndexManifestEntity`.
  - Indexes: `Note.updatedAt`, `Note.deletedAt`, `Chunk.noteId`, `Embedding.chunkId`,
    `Embedding.modelId`, `NoteTag.noteId`, `NoteTag.tagId`, `AiResult.jobId`,
    `AiSource.resultId`, `ModelPack.role`. `TagEntity.normalizedName` is `@Unique` and stores the
    trimmed, lower-cased name used for case-insensitive identity; the display `name` is kept.
  - The note-tag relation is an explicit `NoteTagEntity`, not `ToMany`/`ToOne`. `AiJob.sourceNoteIds`
    is a `LongArray` property mapped to `List<Long>`; the embedding vector is a nullable
    `FloatArray` property because HNSW requires a vector-typed property.
  - Enums are persisted as their `name` strings (`ObjectBox 5.4.2` does not persist Kotlin enums
    directly); mappers convert them back with `valueOf`.
- `data/objectbox/mapper/` holds `toEntity()`/`toDomain()` extension functions. The embedding mapper
  rejects a vector that is null, not exactly 768 floats, or whose `dimensions` is not 768 before any
  row reaches ObjectBox.
- `data/repository/` implements every interface. All operations are `suspend` and run on the injected
  `@IoDispatcher`; multi-entity writes use `store.callInTx` so an exception rolls the transaction
  back. Transactional invariants: note purge (note + note-tags + chunks + embeddings, AI provenance
  untouched), tag delete (tag + note-tags, notes kept), chunk replacement (old chunks and their
  embeddings removed), tag create/update uniqueness checks, and note-tag deduplication. Embedding
  generation, HNSW queries and indexing state transitions are not implemented here.
- `data/di/DatabaseModule.kt` provides the single `BoxStore`
  (`MyObjectBox.builder().androidContext(context).build()`) and a `@Qualifier` `@IoDispatcher`
  (`Dispatchers.IO`). The provider is `@Singleton` and lazy: nothing injects it at startup, so the
  database file is only created when a feature first uses a repository.
  `data/di/RepositoryModule.kt` `@Binds`s every domain repository interface to its implementation.
  `DataStore` stays reserved for preferences; the app never opens a second database.
- `NoteRepositoryImpl` now exposes `observeActive(): Flow<List<Note>>` and
  `purgeDeletedBefore(cutoffMillis: Long): Int`. Observation uses a `MutableStateFlow<Long>` revision
  counter that every note write bumps, mapped to `queryActive()` on the IO dispatcher; there is no
  ObjectBox reactive query and no schema change. Expired soft deletes are purged through the existing
  `deletedAt` index.
- `TagRepositoryImpl.observeAll()` and `NoteTagRepositoryImpl.observeAll()` use the same
  per-repository revision-counter pattern. `observeAll()` emits the current rows immediately and
  re-queries after every successful write that actually changes rows (tag create/update/delete;
  link add/remove/non-empty `deleteForNote`); the tag list is ordered by `normalizedName`, the link
  list by `noteId` then `tagId`. No new entity, index, dependency or reactive-query API is involved.
- Cross-repository staleness is accepted and bounded: a note purge deletes note-tag links inside
  `NoteRepositoryImpl` without bumping the tag-link revision. The pure list builder ignores links
  whose note or tag is missing, so stale snapshots never produce a visible card, chip or filter
  option; the next tag write re-queries and drops them. A crash between `getOrCreate()` and `add()`
  can leave an unused tag row, which stays hidden until the user types that name again. HNSW query
  APIs and the embedding/indexing pipeline are still not implemented.
- Schema/source policy:
  - ObjectBox generates `MyObjectBox` and `app/objectbox-models/default.json` through
    `com.android.legacy-kapt`. The model file is committed and is the schema baseline; never
    hand-edit or delete it. Schema changes happen only through annotations.
  - HNSW: `EmbeddingEntity.vector` is annotated
    `@HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE)`. Generated
    `MyObjectBox.java` carries `.hnswParams(768, ..., HnswDistanceType.Cosine, ...)`;
    `default.json` records the indexed vector property but not its dimensions/distance.
  - The ObjectBox plugin copies the host native library for local unit tests
    (`app/objectbox-jni-windows-x64.dll` on Windows). It is generated and git-ignored via
    `objectbox-jni-*.dll`; do not commit it.
- JVM ObjectBox tests (`app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt`) open a real
  store in a temporary directory, close it before deleting the files, and provide `reopenStore()`
  against the same directory. They run under `testDebugUnitTest` with no emulator.

## Runtime Boundaries

- ObjectBox is the single local database. DataStore holds small preferences only.
- LiteRT-LM and MediaPipe Text Embedder are separate native stacks. Each is hidden behind an
  interface in `ai/` so it can be faked in tests and initialized off the main thread.
- Model files live outside the APK, under app-specific external storage. They are never bundled in
  `assets/` and never added to the APK.
- No backend, no accounts, no sync, and no cloud AI. The only network operation is the one-time
  model pack download, which owns the `INTERNET` permission. Inference stays offline.
- The app declares `android.permission.INTERNET` (normal, install-time) for the download engine
  only. `app/build.gradle.kts` excludes
  `com.google.android.datatransport:transport-backend-cct`, the only network-capable upload backend
  in the MediaPipe telemetry chain, while keeping `transport-runtime` available for MediaPipe to
  link. Do not re-add the backend. No broad storage permission is declared; model files live in
  app-private storage.
- WorkManager contributes `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED` and
  `FOREGROUND_SERVICE` to the merged APK; none of them grants network egress.
- Data must not leave the device through Android Backup: `android:allowBackup="false"` and
  `res/xml/data_extraction_rules.xml` exclude every supported backup domain, including
  device-protected storage (`device_*`), from cloud backup and device transfer. Cross-platform
  transfer is not configured because Thoughts has no non-Android counterpart; if one is added, its
  rules must exclude the same domains. The in-app export/import feature is the only supported
  backup path. Do not re-enable Auto Backup.

## Build Configuration

- AGP `9.5.1`, Gradle `9.9.0`, Kotlin `2.3.20` through AGP's built-in Kotlin integration.
- `minSdk 29`, `compileSdk`/`targetSdk 37`, Java toolchain 17.
- Versions are pinned in `gradle/libs.versions.toml`. Do not hardcode versions in module scripts.
- UI: Compose BOM `2026.09.00`, Material 3, Navigation 3 (`androidx.navigation3`).
- DI: Hilt `2.60.1` through KSP (`2.3.13`).
- Known build constraints, do not regress them silently:
  - `org.gradle.configuration-cache=false` because the ObjectBox 5.x plugin's `objectboxPrepareBuild`
    task captures a `Project` reference. Re-enable only if the plugin becomes compatible.
  - ObjectBox code generation uses `com.android.legacy-kapt` (AGP 9 built-in Kotlin has no
    `org.jetbrains.kotlin.kapt`). ObjectBox 6.x experimental KSP is the future alternative.
  - `init.sh` clears the deprecated `ANDROID_PREFS_ROOT` variable; AGP 9 rejects it when it
    conflicts with `ANDROID_USER_HOME`/`ANDROID_HOME`.

## Verification Surfaces

- Unit tests: `./gradlew testDebugUnitTest`. This includes the ObjectBox JVM repository suite,
  which needs the plugin-copied host native library but no emulator or device, plus the Notes
  ViewModel, `NoteListBuilder`, Markdown parser/editing and repository-observation suites. The
  model-pack slice adds `ModelPackDownloaderTest` (progress, resume, 200-ignores-Range, checksum,
  overshoot/total mismatch, retry/backoff, exhaustion, truncated body, preflight, cancellation,
  unconfigured manifest, already-installed/adoption, `verifyInstalled`), `DownloadProtocolTest`
  (Range/Content-Range/status classification), `FileModelPackFileStoreTest` (append/truncate,
  SHA-256 vectors, atomic install, safe names), `PinnedModelPacksTest`, and the real-ObjectBox
  `ModelPackDownloadPersistenceTest`. The default suite opens no socket, loads no model, and needs no
  device. The environment-gated `RealModelPackDownloadTest` (`THOUGHTS_MODEL_REAL_DOWNLOAD=1`) is the
  sole exception: it downloads the two hosted `model-packs-v1` artifacts to a temporary directory,
  asserts exact size/SHA-256/`INSTALLED` with monotonic progress, deletes the files, and is skipped
  (never downloading) without the variable.
- Instrumented Compose tests: `./gradlew connectedDebugAndroidTest` (requires a running emulator).
  `NoteEditorCrudTest` covers create/edit, activity relaunch, and delete/undo/expiry;
  `TagManagementTest` covers UI tag add/remove, case-insensitive resolution, one/two-tag AND
  filtering, the filtered-empty state, and filter persistence across navigation and activity
  recreation; `HomeSearchTest` covers query entry, ranked results, the no-results state, clear
  search, query+tag composition and the search-field accessible label; `AppNavigationTest` covers
  the shell. Every suite uses `clearLibrary()`.
- Screenshot tests: `./gradlew updateDebugScreenshotTestDefaultTestSuite` regenerates references
  under `app/src/screenshotTestDefaultDebug/reference/`, and
  `./gradlew testDebugScreenshotTestDefaultTestSuite` compares against them. The suite uses Compose
  Preview Screenshot Testing through the AGP `screenshotTest` test suite, debug variant only, with
  engine `0.0.1-alpha17`. Release unit tests are enabled in `app/build.gradle.kts` because Compose
  Preview registers a release preview task and AGP 9 disables release unit tests by default; AGP 9
  hides the old `enableUnitTest` property, so the host-test builder entry is used instead.
- Static analysis: `./gradlew :app:lintDebug`.
- Startup gate: `./init.sh` runs `gradlew --version` plus `assembleDebug` as the session baseline and
  must never start a long-running process. Post-change verification runs focused feature checks and
  does not repeat the baseline build when those checks already compile the changed variant's sources
  and resources.
