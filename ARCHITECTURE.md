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
| `domain/` | Pure Kotlin models, enums, use cases, repository interfaces, and ports, including the stream-based backup boundary (`domain/backup`), the reindex port (`domain/index`), the model-pack HTTP port (`domain/download`), the AI setup/readiness ports (`domain/setup`: readiness derivation, engine warm-up, download session, license acceptance), the LLM engine port (`domain/inference`), and the summarize/generated-note ports (`domain/ai`). No ObjectBox, Android, Hilt, or AI runtime types. |
| `ai/` | LiteRT-LM engine (`ai/inference`), MediaPipe embedder, prompting (`ai/prompting`), summarization (`ai/summarization`), chunking, indexing, retrieval, the model-pack download engine (`ai/download`), and the setup implementations (`ai/setup`). The chunk-stage indexer lives in `ai/indexing`; `ai/di/InferenceModule` binds the engine and generator, `ai/di/IndexingModule` owns the application scope, `ai/di/ModelDownloadModule` the lazy download graph, and `ai/di/AiSetupModule` binds the setup ports. |
| `feature/` | Feature-scoped ViewModels and UI-state holders, grouped per surface (`notes`, `transform`, `ai`, `settings`). |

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

- `ui/transform/TransformRoute` is the stateful wrapper. `TransformScreen`,
  `SelectableNoteRow` and `TransformPromptScreen` stay stateless so previews and Compose tests can
  render fixed states.
- `feature/transform/TransformSelectionViewModel` is created in `entry<Transform>` with the
  Navigation 3 basic factory and the existing `NoteRepository`, `TagRepository` and
  `NoteTagRepository`. It combines `observeActive()` and the tag/link revision flows with its own
  selection flow through
  `buildNoteList(selectedTagIds = emptySet(), query = "")`. Transform therefore lists every active
  note in `updatedAt` order and never reads the Notes tab's search query or tag filters.
- Selection is a session-scoped `Set<Long>` of `Note.id`. After each emission the ViewModel
  intersects it with the listed note ids and writes the pruned set back to its source flow, so a
  note soft-deleted or purged by any writer disappears from the count and action without an extra
  query. `Select all` selects only the currently rendered notes; notes that arrive later stay
  unselected until it is tapped again. `Deselect all` clears the whole set.
- The picker offers Summarize only and `handoff()` fixes `presetId = "summarize"`. Stable enum/route ids for deferred actions remain readable; the prompt retains defensive unsupported-route handling.
- `handoff()` returns the selected ids in rendered order plus `presetId`, or `null` at zero.
  `TransformRoute` pushes the typed
  `TransformPrompt(sourceNoteIds, presetId)` route only for a non-null handoff, so a deletion race
  cannot create an empty prompt. Back pops to the Transform entry whose ViewModel is still alive,
  preserving the selection; activity recreation restores the typed route arguments.
  Process death recreates the ViewModel with no selection, the same session-scoped limit as the
  Notes filters.
- The prompt screen and the summarize session behind it are documented in
  [Summarize Feature](#summarize-feature); this selection slice still owns only the picker and the
  typed handoff.
- UI tokens: the sticky `Summarize (n)` action uses the AI `tertiary`/`onTertiary`
  pair; the disabled action uses `surfaceContainerHigh`; selected rows add a
  `primary` border plus a display-only checkbox. A row is one merged `Role.Checkbox` target with at
  least 72 dp visual height. The destination `Scaffold` keeps
  `contentWindowInsets = WindowInsets(0.dp)`, so the shell remains the single owner of the
  navigation-bar inset and the action dock sits above the shell bottom bar.
- `app/src/androidTest/.../transform/TransformSelectionTest` seeds the real repositories and covers
  select/deselect/select-all, absence of deferred controls, summarize handoff plus back, the empty state, independence from the
  Notes filters and cross-writer deletion pruning. JVM `TransformSelectionViewModelTest` and
  `TransformPresetTest` cover observation, preset identity and handoff order.

## Summarize Feature

- `domain/inference/LanguageModelEngine.kt` is the engine seam: `LanguageModelRequest` plus
  `LlmEngine.generate(request): Flow<String>`. `domain/ai/SelectionSummary.kt` holds
  `SummaryRequest`/`SummaryEvent` (`Stage`, `Delta`, `Completed`, `Failed`), `SummaryPhase`,
  `SummaryFailure`, the `SelectionSummaryGenerator` port, and
  `SUMMARY_PROMPT_TEMPLATE_VERSION = "summary-v2"`. Neither file imports Android or an AI runtime.
- `ai/inference/LiteRtLmEngine` is the only LiteRT-LM import. One application-scoped single-thread
  executor owns the lazily initialized CPU `Engine` and every `Conversation`. A load requires an
  `INSTALLED` LLM row that matches `PinnedModelPack.matchesInstalled`, the absolute file from
  `ModelPackFileStore.finalPath`, a matching file size, and `Engine.initialize()` returning; a failed
  initialization is never closed. Each generation creates a fresh conversation
  (`SamplerConfig(topK = 10, topP = 0.95, temperature = 0.0)`) and closes it once in `NonCancellable`
  cleanup after `cancelProcess()`. Only `model_load_ms` and the model version are logged.
- `ai/prompting/SummaryPrompt` owns the versioned templates and the conservative character-based
  budget: 2,048 context, 512 output reserve, 200 prompt reserve, 1,100 map input and 160 map output
  tokens. Each retained source is processed separately: a short note uses one request;
  a long note is segmented and mapped/reduced within that note only, up to three reduce levels.
  Rendered user/system instructions and bounded titles count toward request budgets. Oversized
  intermediate outputs or a reduction that cannot fit fail the whole job, without omitting parts.
  Final bodies stream sequentially; there is one Completed event and metrics record overall.
  Source count counts retained inputs; map_steps counts intermediate requests across all sources.
- `ai/prompting/SourceSummaryMarkdown` owns ordinal source headings for multi-source output.
  Display titles are whitespace-normalized, Markdown-escaped and bounded to 160 UTF-16 characters;
  model prompt titles are bounded to 128. Original source titles remain unchanged in provenance.
  The incremental body formatter demotes model headings and escapes fence/HTML/setext markers,
  buffering only a bounded leading prefix and whitespace; no-newline prose still streams live.
  Completed Markdown equals concatenated normalized deltas. First-token timing starts at actual
  final-stream model text, never synthetic section headings. Per-request output caps remain;
  there is no global source-count/output truncation, so latency/output grow with the selection.
- `feature/transform/TransformPromptViewModel` owns one prompt session. It resolves the preset
  (`SUMMARIZE` only; unknown ids fall back, other presets show `UNSUPPORTED_PRESET`), loads and
  filters active non-blank sources (`EMPTY_SOURCES` otherwise), fails leftover incomplete AI jobs,
  creates one `SUMMARIZE`/`SELECTION` job (`promptTemplateVersion = "summary-v2"`), and maps stream
  events to `PREPARING`/`SUMMARIZING_PART`/`WRITING_FINAL`/`COMPLETED`/`CANCELLED`/`FAILED`. Deltas
  are buffered and flushed about every 50 ms; completion replaces the buffer with the final Markdown.
  Stop/back/`onCleared` cancel the collection and mark the job `CANCELLED`; nothing is persisted.
- `ui/transform/TransformPromptScreen` is stateless and `ui/TransformPromptRoute` collects once and
  handles back. The screen uses `contentWindowInsets = WindowInsets(0.dp)`, keeps the shell as the
  only navigation-bar inset owner, and renders the context card, stage status, labelled editable-only-
  after-completion preview, and one dock per phase. Stable test tags and polite live regions avoid
  per-token announcements.
- `domain/ai/GeneratedNoteRepository.kt` and `data/repository/GeneratedNoteRepositoryImpl` own the
  accepted save. One ObjectBox transaction creates the AI Result, rank-ordered AI Sources
  (`chunkId = null`, title snapshot, 200-character whitespace-collapsed excerpt), and an active
  `origin = AI` Note with `aiResultId` and `indexState = STALE`, then links the result's
  `savedNoteId`; after commit it notifies the note revision flow and schedules indexing.
  `AiRepository.failIncompleteJobs(atMillis, error)` fails only non-terminal jobs created at or
  before `atMillis`.
- `Navigation.kt` builds the prompt factory from the route, the localized plural title, the
  resolved app language (`AppLanguage`, from `AppLanguageStore`), the pinned LLM version, and
  `AiEntryPoint` ports. `feature`/`ui` never import `ai` or `data`; the LLM version comes from the
  compiled pins.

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
  `INDEXED` is never written here because embeddings do not exist yet. Chunk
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
  explicitly mean embeddings or successful lexical algorithm processing are pending.
- The editor calls `ReindexScheduler.schedule(noteId)` once after each successful changed save,
  including a blank-body save; no-op flushes and failed saves do not schedule. Nothing starts
  indexing at app startup, and there is no recovery sweep yet.
- WorkManager is deliberately not used for chunking: this stage is cheap, bounded, model-free text
  processing, so deterministic in-process passes keep save-to-chunk behavior testable. The port is
  the seam for `embedding-pipeline`, which owns WorkManager (model loading, constraints, retries,
  cancellation) and consumes `CHUNKED` notes, sets `INDEXING`, and adds embeddings,
  and only then sets `INDEXED`. The implemented composition keeps chunking in-process
  and enqueues the embedding pass; lexical retrieval computes transient metadata on demand.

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
- `PinnedModelPacks.PRODUCTION` is the single production manifest constant, one entry per role. The LLM
  entry pins official Gemma4 E2B revision `2e12bfd869b2962984f97a1f2a26807316d534cc` on Hugging Face:
  `gemma-4-E2B-it.litertlm` (`LITERTLM`, 2,588,147,712 bytes, Apache2). Historical GitHub release
  `model-packs-v1` remains immutable. The unchanged embedding pack is `embedding_gemma.task`
  (`TASK`, 183,816,181 bytes), each with its lowercase SHA-256. Both sources are official and
  immutable per revision/version; no pack is mirrored in a project release, and changing a pin requires
  a new immutable revision or versioned path plus a fresh size/SHA-256 verification. Blank
  pins remain only a synthetic test shape. Validation is fail-closed and rejects partial pins,
  non-HTTPS URLs, non-lowercase-64-hex digests, non-positive sizes, blank versions, and unsafe file
  names. No remote manifest fetch, update check, or version negotiation exists.
- `ModelPackFormat` keeps `LITERTLM` and `TASK` and adds `TFLITE`. Enums are persisted by name in a
  string column, so `TASK` rows stay readable and no schema change is needed.
- `model-packs/NOTICE.txt` ships the model notices, `model-packs/APACHE-2.0.txt` the Apache 2.0 text
  used by Gemma 4 E2B, and `model-packs/GEMMA_TERMS.md` the Gemma terms that apply to EmbeddingGemma;
  models and notices are not packaged in the APK. The app states the licence split and shows the same
  notice sentence as a non-translatable string, and requires local acceptance before the first download
  (see "AI Setup and Readiness").
- The engine itself starts no session; `ModelSetupCoordinator` owns the caller, session lifetime,
  progress presentation, retry, and license gating. The shell resolves `AiEntryPoint` at startup, so
  the graph is constructed and the file-store provider may create the app-private `models/`
  directory; no request, download, or model load starts before `downloadAll()` is called. The later
  model loader must trust an `INSTALLED` row written by this engine or call `verifyInstalled(role)`;
  it must never load a mismatched file.
- `HttpURLConnectionModelPackHttpClient` is not exercised by the default unit suite;
  `FakeModelPackHttpClient` is the deterministic seam for progress, resume, retry, and corruption
  cases. The opt-in `RealModelPackDownloadTest` is the only test that opens a socket.

## AI Setup and Readiness

- `domain/setup/AiReadiness.kt` owns the pure, total `deriveAiReadiness(packs, indexManifest)`. Only
  an `INSTALLED` pack row is usable; absent, `CORRUPT`, and `FAILED` rows are not. The first row per
  role wins. Transform is ready with the language pack only; Ask needs both packs plus a usable index
  marker (`embeddingModelId` non-blank and `hnswIndexVersion > 0`). The product state is `READY` only
  when both capabilities are ready, `NOTES_ONLY` when no pack is usable, and `DEGRADED` otherwise.
  Because no writer seeds the index markers yet, a successful install produces `DEGRADED` with Ask
  blocked by the index; `embedding-pipeline` now writes those markers to make `READY` reachable in
  production. Tests seed them to cover `READY`.
- `domain/setup/AiEngineWarmup.kt` is the transient, process-wide engine handshake port
  (`Cold -> Warming -> Warm | Failed(NOT_INSTALLED | STALE_PACK)`). `ai/setup/InstalledPackEngineWarmup`
  is the production binding: it reads the required rows (LLM for Transform; LLM + EMBEDDING for Ask),
  fails `NOT_INSTALLED` unless each row is present and `INSTALLED`, fails `STALE_PACK` unless
  `PinnedModelPack.matchesInstalled` accepts every field (role, runtime, format, version, file name,
  size, SHA-256, source URL, license), and otherwise reaches `Warm`. It reads no model bytes and loads
  no runtime. The later loader replaces this binding behind the same port and keeps the visible
  `Warming -> Warm/Failed` contract.
- `domain/setup/ModelSetup.kt` is the session port; `ai/setup/ModelSetupCoordinator` is an
  application-scoped `@Singleton` on the existing `@ApplicationScope` scope. `downloadAll()` is
  single-flight, downloads the LLM first and the embedding pack only after the LLM reaches
  `Installed`/`AlreadyInstalled`, and survives leaving the setup screen. `cancel()` cancels the job;
  the engine keeps the partial and persists `ABSENT`. A process kill cancels the in-process session
  and the next call resumes from the partial. There is no WorkManager, notification, or foreground
  service.
- `domain/setup/LicenseAcceptanceStore.kt` is backed by
  `data/preferences/DataStoreLicenseAcceptanceStore` in the `ai_setup.preferences_pb` preference file,
  key `gemma_terms_accepted_at` (epoch milliseconds). `data/di/PreferencesModule` provides the
  DataStore. No ObjectBox table, entity, or schema change is involved. Acceptance is required before
  the first download in both the UI enabled state and `AiSetupViewModel.downloadAll()`; checking the
  box alone persists nothing.
- `ModelPackRepository.observeAll()` and `IndexManifestRepository.observe()` are revision-counter
  flows (same pattern as the note/tag repositories): the initial value emits immediately, and every
  successful `upsert`/`delete` re-queries. No ObjectBox reactive-query API, column, index, or schema
  change is involved.
- `feature/ai/AiSetupViewModel` combines the pack rows, index manifest, license flow, session
  status/active flag, and both warm-up phases into one immutable `AiSetupUiState` with
  `distinctUntilChanged()`. It exposes `setLicenseChecked`, `acceptLicense`, `downloadAll`,
  `retryDownload`, `cancelDownload`, and `prepare(capability)`. `AiEntryPoint` exposes only domain
  ports and the compiled `PinnedModelPack` list, so `feature`/`ui` never import `ai` or `data`.
- `AiSetup` is a nested Navigation 3 destination pushed on the current top-level back stack from
  Settings and from both AI gates. `ui/ai/AiSetupScreen` is stateless and single-owner of its
  `Scaffold` inset (`contentWindowInsets = WindowInsets(0.dp)`); the shell keeps the navigation-bar
  inset. `ui/ai/AiSetupGate` is the shared gate card. Transform renders it between the top app bar and
  the selection header and disables `Summarize (n)` until the handshake is `Warm`; Ask AI renders it above
  the existing placeholder content. Settings shows the product state, both capabilities, and the
  `Open AI setup` action.
- The setup screen shows the readiness state and both capability rows, the total remaining download
  size from the compiled pins, per-row downloading/retrying/verifying/installed/failed/redownload
  states with a percent progress bar, the storage hint, the verbatim Gemma notice plus browser link,
  the acceptance checkbox or accepted row, and localized error banners for network/checksum/size,
  blocked storage, and engine failures. All copy lives in `values/` and `values-es/`; the notice is
  `translatable="false"` and byte-exact in both files.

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
  generation and indexing state transitions belong to the embedding pipeline; the HNSW
  nearest-neighbour read lives in `EmbeddingRepositoryImpl.nearestNeighbors`.
- `data/di/DatabaseModule.kt` provides the single `BoxStore`
  (`MyObjectBox.builder().androidContext(context).build()`) and a `@Qualifier` `@IoDispatcher`
  (`Dispatchers.IO`). The provider is `@Singleton` and lazy: nothing injects it at startup, so the
  database file is only created when a feature first uses a repository.
  `data/di/RepositoryModule.kt` `@Binds`s every domain repository interface to its implementation.
  `data/di/PreferencesModule` provides the `ai_setup` `PreferenceDataStore` used only for the Gemma
  Terms acceptance timestamp; the app never opens a second database.
- `ModelPackRepositoryImpl.observeAll()` and `IndexManifestRepositoryImpl.observe()` use the same
  revision-counter pattern. They emit the current rows immediately and re-query after every
  successful write, so readiness reacts to an install or a new index manifest without a schema
  change.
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
  can leave an unused tag row, which stays hidden until the user types that name again. HNSW querying
  is implemented (see Semantic Retrieval); lexical scoring is implemented (see Lexical Retrieval); ranking fusion, thresholds and the bounded context are implemented (see Hybrid Ranking). Ask UI and grounded prompting are described below; physical acceptance remains future work.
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
  interface in `ai/` so it can be faked in tests and initialized off the main thread. The LLM is
  reached only through `domain/inference/LlmEngine`; `ai/inference/LiteRtLmEngine` is the single
  LiteRT-LM adapter and owns the engine executor and conversation lifecycle.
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
- `minSdk 29`, `compileSdk`/`targetSdk 37`, Java toolchain 21. LiteRT-LM `0.19.1` ships Java 21
  bytecode, so `compileOptions` and `kotlin { jvmToolchain(21) }` must stay on 21 for compilation and
  ObjectBox kapt stub generation.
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
  sole exception: it downloads the two pinned official artifacts (Gemma 4 E2B IT and the
  EmbeddingGemma task, about 2.77 GB) to a temporary directory,
  asserts exact size/SHA-256/`INSTALLED` with monotonic progress, deletes the files, and is skipped
  (never downloading) without the variable.
- AI readiness suite: `AiReadinessTest` covers the full capability matrix, blocker order, index
  markers, duplicate/missing rows, and `matchesInstalled`; `AiSetupViewModelTest` covers the combined
  state, license gating, single session, progress/error mapping, cancellation, and warm-up
  preparation; `ModelSetupCoordinatorTest` proves LLM-before-embedding, skip-on-failure,
  single-flight, and cancellation with the real downloader and fakes; `InstalledPackEngineWarmupTest`
  proves Warm/NOT_INSTALLED/STALE_PACK/idempotence; `DataStoreLicenseAcceptanceStoreTest` proves the
  default, accept, reopen, and clear mappings. None opens a socket or loads a model.
- Summarize suite: `SummaryPromptTest` covers one-source prompt shapes, rendered budgets,
  segmentation conservation, language and matching v2 versions. `LlmSummaryGeneratorTest` covers
  related/unrelated EN/ES fixtures, isolated short/long calls, within-source reduction, live
  no-newline streaming, exact assembly, retained-source metrics, failure/cancellation and no
  aggregate truncation. `SourceSummaryMarkdownTest` covers safe deterministic labels, split
  Markdown prefixes and streaming normalization. `TransformPromptViewModelTest` covers
  clearing earlier source text after a later failure, alongside existing draft/job behavior; `GeneratedNotePersistenceTest` (2, real ObjectBox) proves the transactional
  AI Result/source/note write, rank order and title snapshots; `AiRepositoryInterruptedJobsTest` proves
  only non-terminal jobs become `FAILED`. None loads a real model.
- The opt-in `RealSummaryDeviceTest` is the only test that may load the real LLM. It assume-skips
  before touching the engine unless `thoughtsRealModel=1` and the pinned file exists, seeds two short
  notes and the exact pinned row, then asserts a non-blank Markdown result and logs
  `first_token_ms`, `elapsed_ms`, `source_count` and the model version without note text.
- AI setup instrumented suite: `AiSetupTest` covers notes-only setup and gates, the license-before-
  download button state, remembered acceptance, degraded/ready with seeded pins and index markers,
  and Settings/Transform setup push/back. It never taps the enabled download action. `AppNavigationTest`
  seeds an installed language pack before the Transform handoff and covers the Settings -> setup ->
  back case; `TransformSelectionTest` seeds the same pack before its prompt handoff. The navigation
  and selection suites use a non-exported debug-only `SummaryTestActivity`, with an explicit
  composition-root `SelectionSummaryGenerator` override supplied on every recreation. Their summarize,
  editable-save/provenance, discard, and stop flows load no real model; the production default is unchanged.
  `RealSummaryDeviceTest` is the only opt-in real-model test and
  assume-skips without its argument and file.
- Instrumented Compose tests: `./gradlew connectedDebugAndroidTest` (requires a running emulator).
  `NoteEditorCrudTest` covers create/edit, activity relaunch, and delete/undo/expiry;
  `TagManagementTest` covers UI tag add/remove, case-insensitive resolution, one/two-tag AND
  filtering, the filtered-empty state, and filter persistence across navigation and activity
  recreation; `HomeSearchTest` covers query entry, ranked results, the no-results state, clear
  search, query+tag composition and the search-field accessible label; `AppNavigationTest` covers
  the shell. Every suite uses `clearLibrary()`.
- Screenshot tests: `./gradlew updateDebugScreenshotTestDefaultTestSuite` regenerates references
  under `app/src/screenshotTestDefaultDebug/reference/`, and
  `./gradlew testDebugScreenshotTestDefaultTestSuite` compares against them. The AI setup slice adds
  notes-only, downloading, failed, degraded, ready, 320 dp/1.3x setup previews and a warming
  Transform gate, and updates the Ask AI and Settings references. The summarize slice replaces the
  old prompt-summary reference with streaming, completed, saved, engine-error, unsupported-preset,
  dark and 320 dp/1.3x summary previews (7 references). The suite uses Compose
  Preview Screenshot Testing through the AGP `screenshotTest` test suite, debug variant only, with
  engine `0.0.1-alpha17`. Release unit tests are enabled in `app/build.gradle.kts` because Compose
  Preview registers a release preview task and AGP 9 disables release unit tests by default; AGP 9
  hides the old `enableUnitTest` property, so the host-test builder entry is used instead.
- Static analysis: `./gradlew :app:lintDebug`.
- Startup gate: `./init.sh` runs `gradlew --version` plus `assembleDebug` as the session baseline and
  must never start a long-running process. Post-change verification runs focused feature checks and
  does not repeat the baseline build when those checks already compile the changed variant's sources
  and resources.

## Embedding Pipeline

- `domain/embedding/TextEmbedder` is the runtime-independent 768-float port; `domain/index/EmbeddingScheduler` separates scheduling from note editing. `ai/embedding/MediaPipeTextEmbedder` lazily creates MediaPipe Text Embedder on one daemon executor and confines native calls to that thread, after installed-row/pin/path/size validation. `TextFormatContext` uses `RETRIEVAL_DOCUMENT` with a bounded title or `RETRIEVAL_QUERY` without one. Quantization and L2 normalization remain disabled for the existing COSINE HNSW index.
- `EmbeddingInputFormatter` bounds the deterministic character-based token estimate, including template/title, to 512. It cuts text at a word boundary without splitting surrogate pairs; the estimate is a heuristic rather than an exposed tokenizer measurement.
- `EmbedNoteUseCase` accepts `CHUNKED`, interrupted `INDEXING`, or `FAILED` retries; all state writes use the body-guarded CAS. It gathers and validates all vectors, rechecks note/chunks, persists embeddings and manifest markers, then writes `INDEXED`. Cancellation propagates and leaves `INDEXING`; other failures mark only the still-current body. Lexical version stays unchanged (initially 0).
- `IndexingModule` composes in-process chunking followed by per-note WorkManager enqueue. A plain `CoroutineWorker` resolves a production Hilt entry point; there is no `hilt-work` dependency or custom worker factory. Worker metadata/file preflight runs before the use case, so absent/mismatched packs preserve `CHUNKED` without constructing a native engine. Saves use unique per-note `REPLACE`. An embedding-pack install triggers a unique backlog `KEEP`: discovery on `Dispatchers.IO` sorts active `CHUNKED`/`INDEXING` notes by `updatedAt`, then id, takes 50, and awaits per-note `KEEP` enqueue operations. Each note owns its retry chain (three total transient attempts); backlog dispatch cannot cancel it or overwrite its outcome with another note's success. This is one bounded pass, not a startup recovery sweep.
- Build-only `buildSrc` pins ASM `9.9` for the Java visitor and real-AAR guard. The small abstract factory lives in `app/build.gradle.kts` and compiles against that script's existing AGP `9.5.1` classpath; `buildSrc` has no AGP/Kotlin plugin dependency, avoiding parent-classloader API identity conflicts. Public `transformClassesWith` with `InstrumentationScope.ALL` registers for every app variant. Only `com.google.mediapipe.tasks.core.logging.TasksStatsLoggerFactory` is selected. Its public `create(Context,String,String):TasksStatsLogger` ABI stays intact; the sole static `TasksStatsProtoLogger.create(Context,String,String):TasksStatsProtoLogger` invocation becomes the existing `TasksStatsDummyLogger.create(Context,String,String):TasksStatsDummyLogger`. This avoids MediaPipe initializing the excluded CCT telemetry backend. No shadow class, runtime dependency or model change is introduced. The visitor fails the build unless exactly one expected method/call is found; upgrades must recheck pinned bytecode and real inference. Build-logic tests transform the real tasks-core 1.2.2 AAR and write pre-dex output to `buildSrc/build/reports/mediapipe/TasksStatsLoggerFactory.class`.
- Default tests use fakes/local small files and skip real embedding before model access. Only `RealEmbeddingDeviceTest` with `thoughtsRealEmbedding=1` loads the manually provisioned pinned model, verifies document/query vectors and repeated-input cosine. Its test data is disposable; final bilingual airplane-mode acceptance remains on a compatible physical phone.

## Semantic Retrieval

- `domain/retrieval/SemanticRetrieval.kt` owns the `SemanticRetriever` port, `RetrievedChunk`
  (chunk/note ids, note title, ordinal, text, offsets, raw cosine distance), `SemanticSearchResult`
  (hits, `examinedCandidates`, `candidateLimitReached`), `EmbeddingNeighbor`, and the constants
  `DEFAULT_RESULT_LIMIT = 8`, `MAX_RESULT_LIMIT = 20`, `CANDIDATE_FACTOR = 4`,
  `MAX_CANDIDATES = 50` with `candidateBudget(limit) = min(limit * 4, 50)`.
- `EmbeddingRepository.nearestNeighbors(queryVector, maxResults)` is the single HNSW read. It rejects a
  non-positive limit, a vector that is not exactly 768 floats, and non-finite values before `read { }`,
  then queries `vector.nearestNeighbors(vector, maxResults).and(modelId.equal(EMBEDDING_MODEL_ID))`
  and runs `Query.findWithScores()`. That API requires no `order`/`filter`/`comparator`; results are
  mapped through `ObjectWithScore.get()`/`score`, re-filtered by `modelId` in Kotlin, and sorted by
  `(distance, chunkId)`. Scores are ObjectBox's raw cosine distance (lower = closer) and are never
  converted to a similarity here.
- `ChunkRepository.getByIds` and `NoteRepository.getByIds` answer one `id.oneOf(LongArray)` query each
  and return an empty list for an empty id set, so candidate mapping is two bounded reads rather than
  a scan.
- `ai/retrieval/EmbeddingSemanticRetriever` (`@Singleton`, bound by `ai/di/RetrievalModule`, exposed to
  `feature/` as `AiEntryPoint.semanticRetriever()`) embeds exactly one `QUERY` input without a title,
  re-checks the 768/finite invariant (`EmbeddingUnavailableException`), reads the bounded neighbours,
  keeps only candidates whose chunk and note exist, whose note is not soft-deleted and is
  `IndexState.INDEXED`, deduplicates by chunk, sorts by `(distance, chunkId)`, and takes `limit`.
  `examinedCandidates` counts the raw neighbours and `candidateLimitReached` reports that the whole
  budget was consumed. Retrieval never reads `IndexManifest`, never retries with a larger budget,
  never caches, and never writes; `CancellationException` and embedder failures propagate unchanged.
- `HnswEmbeddingQueryTest` proves the query on a real temporary store against brute-force cosine over
  the vectors read back from disk (24 rows, k = 5: exact ordering agreement, ~zero distance for an
  identical vector, repeatability, foreign-model exclusion, delete visibility, store reopen).
  `SemanticRetrieverTest` and `SemanticRetrievalPersistenceTest` cover the port contract and the real
  store mapping/filtering. `RealSemanticRetrievalDeviceTest` (`thoughtsRealRetrieval=1`) is the only
  opt-in real-model gate: it seeds the agreed six-note EN/ES fixture through the production
  `EmbedNoteUseCase` and asserts each question retrieves its own note and chunk in the top 3.





## Official Embedding Task Packaging Correction (2026-11-15)

The original raw TFLite pin cannot initialize MediaPipe's SentencePiece preprocessor: it contains no associated tokenizer and fails with an empty `ExternalFile`. The official `embedding_gemma.task` ZIP provides the required `sentencepiece.model` and manifest alongside **byte-identical weights**. It is now pinned as `TASK`, version `embeddinggemma-300m-task-v1`, at the explicit versioned source:

`https://storage.googleapis.com/mediapipe-models/text_embedder/embedding_gemma/int4int8/1/embedding_gemma.task`

The task has 183,816,181 bytes and SHA-256 `913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad`. Its `gemma.tflite` entry has 179,132,472 bytes and SHA-256 `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a`, exactly the historical raw model pin. `sentencepiece.model` has 4,683,319 bytes and SHA-256 `d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7`. The 50-byte `manifest.pb` hashes to `c476161445720a7eb8e418927ad668e0dc6aa8945d6cf559adbd0b609241fe85`. The versioned `/1/` artifact was downloaded and independently hashed, matching the discovery `latest` copy; `latest` is not the production URL. No weights, LLM pin, runtime dependency, backend or schema changed. The family vector model id stays `embeddinggemma-300m`; manifest version follows the new pinned task version.

Existing raw-installed rows fail `matchesInstalled` and the worker preflight; setup downloads the new filename or hash-adopts an already provisioned task. The downloader's `AlreadyInstalled` fast path now requires matching full pin metadata, so old rows cannot bypass verified adoption of the new task file. Old raw files are left as historical local artifacts; no automatic destructive cleanup or schema migration occurs. Downgrading to the raw pin restores the tokenizer failure. The app continues enforcing local Gemma acceptance, HTTPS, exact size and SHA-256; the official tokenizer uses the same Gemma Terms of Use. No app inference download or remote manifest/update check is added.

This is a supporting packaging correction discovered by the mandatory real-model gate, replacing the earlier claim that the raw TFLite artifact alone is loadable. Existing accepted-feature evidence describes its original revision and remains untouched. New default, real-model and packaging evidence must target this task pin.

## Lexical Retrieval

- `domain/retrieval/LexicalRetrieval.kt` exposes model-free `LexicalRetriever`, raw-positive `LexicallyScoredChunk`, `LexicalSearchResult` (eligible corpus count and scorer version), and `LEXICAL_SCORER_VERSION = 1`. `AiEntryPoint.lexicalRetriever()` exposes only domain types. `RetrievalModule` composes the retriever with an injectable background dispatcher (production `Dispatchers.Default`); database work remains on IO.
- `LexicalCorpusRepository.snapshot()` materializes notes/chunks from a single ObjectBox read transaction. `ObjectBoxLexicalCorpusRepository` retains only active CHUNKED/INDEXED sources with positive ids, nonnegative ordinals, current chunk version, valid original UTF-16 offsets/text and lowercase UTF-8 SHA-256. It does not require vectors. `CURRENT_CHUNK_VERSION` lives in the domain chunk model; `NoteChunker.CHUNKER_VERSION` aliases it so storage never imports `ai`.
- `LexicalTokenizer` applies ROOT lowercase, NFD mark removal and Unicode letter/digit runs plus fixed conservative ES/EN stopwords. Query tokens are distinct/sorted. No stemming, prefix/date/phrase interpretation, translation or caching occurs. Accents including ñ fold; numeric date components and month names survive.
- `Bm25LexicalScorer` uses the complete eligible corpus (including empty filtered fields), per-chunk body-or-title document frequency, body length average clamped to 1, and `idf=ln(1+(N-df+0.5)/(df+0.5))`. Per term, body contribution is `tf*2.2/(tf+1.2*(0.25+0.75*L/avgL))`, plus binary title contribution 2, multiplied by IDF. Positive finite hits sort by descending score then chunk id; duplicate chunk ids collapse but distinct chunks from one note remain. Only result count is bounded (default 8, maximum 20), not corpus statistics.
- `ChunkLexicalRetriever` validates limits before storage, bypasses storage for zero-token queries, checks cancellation throughout tokenization/scoring and before publication, and propagates failures without partial results. No model/network fallback is present. A successful nonempty corpus pass (even no match) atomically publishes lexical version 1, never lowering a newer version; empty queries/corpora do not publish it.
- Lexical metadata is transient. The manifest marker means successful on-demand algorithm processing, not persistent statistics, complete index coverage or a readiness change. `IndexManifestRepository.update` transforms the latest row within one write transaction, reuses the sole row, avoids equal writes/events, and notifies after commit. The chunk and embedding writers use the same atomic transform with existing field ownership; `upsert` remains explicit whole-row replacement for fixtures/replacement callers.
- JVM tokenizer/scorer/retriever tests and real temporary ObjectBox integration cover arithmetic, tokenization, bilingual names/dates, source validity/mapping, current-title/body/delete/reopen visibility, read isolation, cancellation/failure and concurrent manifest fields. Fusion, thresholding, note deduplication and the context budget are implemented in Hybrid Ranking; Ask UI and grounding are described below; physical acceptance remains separate work.

## Hybrid Ranking

- `domain/retrieval/HybridRetrieval.kt` owns the `HybridRetriever` port, `HybridChunk` (chunk/note identity,
  note title, ordinal, text, offsets, fused score, optional normalized lexical score and optional semantic
  similarity), `HybridSearchResult` (hits plus both raw pool sizes), and the constants
  `HYBRID_LEXICAL_WEIGHT = 0.4`, `HYBRID_SEMANTIC_WEIGHT = 0.6`, `MIN_HYBRID_SCORE = 0.4`,
  `DEFAULT_CONTEXT_CHUNKS = 6`, `MAX_CONTEXT_CHUNKS = 8`, `HYBRID_CANDIDATE_LIMIT = MAX_RESULT_LIMIT` (20),
  `MAX_CHUNKS_PER_NOTE = 3`, `CONTEXT_ESTIMATED_TOKEN_BUDGET = 1_336` and `CONTEXT_CHUNK_OVERHEAD_TOKENS = 16`.
  `estimatedContextTokens(title, text)` is `16 + ceil(title chars / 4) + ceil(text chars / 4)`, mirroring the
  accepted summary budget arithmetic (`2,048 - 512 - 200`).
- `ai/retrieval/HybridScoreFusion` is a pure object with no coroutines, storage, logging or cache. Lexical scores
  are `raw / maxRaw` over the fixed 20-candidate pool; semantic scores are `(1 - distance)` clamped to
  `0.0..1.0`, an absolute cosine similarity; the fused score is exactly `0.4 * lexical + 0.6 * semantic`, with
  an absent component contributing `0.0` and no renormalization, so a lexical-only chunk tops out at `0.4`.
  Duplicate chunk ids collapse to the best raw lexical score and the closest distance, and source fields come
  from the lexical hit when both pools contain the chunk. Non-finite values and scores below the inclusive `0.4`
  floor are dropped; ties break by fused descending, then semantic similarity descending (`null` as `0.0`), then
  lexical score descending (`null` as `0.0`), then ascending `chunkId`; at most 3 chunks survive per note; and
  chunks are added in fused-rank order while they fit the 1,336-token estimate. An oversized chunk is skipped
  without truncation and the scan continues, so long chunks can under-fill rather than shrink the context.
- `ai/retrieval/WeightedHybridRetriever` (`@Singleton`, bound in `RetrievalModule`, exposed to `feature/` as
  `AiEntryPoint.hybridRetriever()`) validates `limit in 1..8` before any retriever call, returns
  `HybridSearchResult(emptyList(), 0, 0)` for a blank question without calling either retriever, then runs the
  semantic retriever before the lexical one, each with `limit = 20`. That order lets an unavailable embedder fail
  before the full-corpus lexical scan and keeps one heavy stage active at a time. `EmbeddingUnavailableException`,
  storage failures and `CancellationException` propagate unchanged; an exhausted semantic candidate budget never
  triggers a retry; and fusion caches, persists and logs nothing. The only write in the path remains the lexical
  retriever's existing manifest marker.
- Tests: `HybridScoreFusionTest` checks hand-calculated normalization, weights, the inclusive threshold, clamping,
  non-finite drops, ties, chunk union, the per-note cap and the token budget; `HybridRetrieverTest` covers
  defaults, limits, blank queries, call order, propagation and the absence of retries or caching;
  `HybridRankingPersistenceTest` runs both production retrievers over a real temporary ObjectBox store with a
  scripted embedder. `RealHybridRetrievalDeviceTest` (`thoughtsRealRetrieval=1`) is the only hybrid real-model
  gate: it seeds the agreed six-note EN/ES fixture through the production `EmbedNoteUseCase` and asserts the
  expected source is in the top 3 with its supporting fact. That shared fixture writes real lowercase SHA-256
  chunk hashes, because the lexical snapshot validates them before scoring.

## App Language

`domain/settings/AppLanguage.kt` defines `AppLanguage` (`en`, `es`; unknown values fall back to
English) and the `AppLanguageStore` port. `data/preferences/DataStoreAppLanguageStore` persists the
choice in its own `app_language.preferences_pb` file, separate from `ai_setup` so clearing license
acceptance or model setup never resets the language; an absent value means English. The preference
is local only, independent of the Android device locale, and is not part of backup semantics.

`ThoughtsApp` resolves the store through `AppLanguageEntryPoint`, waits for the first value, and
wraps the shell in `ui/AppLanguageProvider`. The provider replaces only the locale of the current
`Configuration` and provides a `LocalContext` wrapper whose resources resolve in that language while
delegating Activity, result-registry, dispatcher and saved-state lookups to the original context.
Every `stringResource`, plural and formatted date switches immediately without recreating the
activity, so running Transform prompts and the Ask session keep their ViewModel state. Settings
offers the two-option selector; Ask and Transform show localized, non-dismissible cross-language
guidance. New Ask/summary executions and Retry read the resolved `AppLanguage`; running executions
and existing drafts keep their snapshot. AI execution language therefore comes from the preference,
never from `LocalConfiguration`.

## Ask AI Session UI

`domain/ai/AskAnswer.kt` defines one question/language snapshot and a cancellable event stream.
`feature/askai/AskAiViewModel` owns one exchange in memory, coalesces streamed text every 50 ms,
flushes completion immediately, and invalidates old executions before cancelling them. Its sole repository dependency checks current source-note availability; it has no saved-state dependency. `AskAiRoute` submits with the resolved app language and enforces the existing Ask capability/warm-up gate.

`AppNavigator` invokes the registered Ask exit hook before switching away, pushing a covering
route or navigating Back. Composition disposal unregisters that hook without clearing the session;
Nav3 entry ViewModel retention therefore preserves configuration recreation. Explicit exits clear
question, draft, sources, error and active work. The production composition root resolves the Hilt
`AskAnswerGenerator`; an explicit nullable test override remains available.
Only the non-exported debug `AskTestActivity` injects a deterministic test stream.

## Ask Answer Pipeline

`LlmAskAnswerGenerator` is a stateless AI adapter over the domain `HybridRetriever`, note/chunk
repositories and existing singleton `LlmEngine`. It runs upstream processing off main and uses a
fresh native conversation per request through the existing adapter. It revalidates retrieved chunk
identity/version/hash/offsets against active CHUNKED or INDEXED notes before freezing context.
No question, job, result, source or note is persisted by answering; lexical manifest publication
remains the retrieval layer's existing write.

`AskPrompt` version `ask-v1` serializes notes and the current question as JSON data. It requires
context-only facts, the execution language and exact localized refusal for absent facts. The entire
system/user text plus a 512-token output reserve must fit the existing 2,048-token character estimate;
whole chunks are skipped in rank order rather than truncated. An overlong question fails before
retrieval; no usable context completes with an app-owned refusal and zero LLM calls. A nonempty but
nonanswering context still calls the LLM: relevance is not a semantic proof of answerability.

Completion includes application-owned distinct source snapshots (note ids, titles, retained chunk ids
and excerpts), never model-parsed navigation ids. Exact model refusals claim no supporting sources.
Sources are collapsed until requested, frozen with the draft, and cleared with the session. Source
opening checks current active-note existence and enters the existing typed editor route; explicit
navigation clears Ask before the editor opens. Deleted/missing sources show localized feedback.

### Native invocation test observation

The debug source set supplies NativeLlmTestObserver with an opt-in callback immediately before
createConversation/sendMessageAsync; it receives the actual SDK configuration/prompt on the engine
owner thread. Ordinary debug has no observer. Release has a no-op with no callback or retained content.
Only the explicit synthetic instrumented test installs it after authorized fixture setup and clears it
in cleanup. Exploratory protocol probes and their direct-engine debug entrypoint were removed for the
pipeline deliverable; production resolves the unchanged domain generator/engine graph. Physical tests preserve downloaded model
metadata/files, license and tags, use notes-only purge, restore the original manifest, and never use
pm-clear/uninstall or a physical connected Gradle task. Private synthetic artifacts are pulled for
review, then test-only phone caches removed. This test seam is not product diagnostics or logging.

Source-open requests have their own monotonically increasing token as well as the execution token.
Selecting a second source invalidates a prior lookup before cancellation, so even a non-cooperative
older read cannot navigate first or cancel the newer selection by clearing the exchange.

## Normal manual library indexing (2026-11-17)

`domain/index/LibraryReindexer` is the Settings-facing port. Its singleton
`ai/indexing/LibraryReindexCoordinator` owns a transient application-scope job and immutable
phase/fixed-snapshot outcome counters. Settings uses an entry-scoped `IndexSettingsViewModel`
that exposes only aggregate counts/timestamps; observing it does not initialize a native model.
Both model rows reuse `AiSetupViewModel` state and the existing setup route.

`IndexStageRunner` serializes automatic editor chunk work, WorkManager embedding execution,
and each manual chunk+embedding sequence with one singleton mutex. Saves do not acquire it.
Manual indexing awaits the existing production use cases, releases the mutex between notes,
and covers the entire captured library rather than the backlog worker's 50-note discovery cap.
Worker REPLACE/KEEP/preflight/retry policies are preserved. No WorkManager work is globally cancelled.

Admission and cancellation are single flight. Explicit Cancel cancels only that job, waits for
cooperative stage cleanup, and leaves an unfinished current revision STALE/retryable. Changed or
deleted snapshot revisions are superseded; a title-only edit is also detected because embeddings
include titles. New notes belong to normal automatic indexing. The manual preflight checks only
the pinned embedding row/local file, so missing LLM/index readiness cannot block rebuilding itself.
A successful unchanged nonempty snapshot updates only `lastFullIndexAt` through manifest.update;
all other markers retain their stage ownership. Empty/partial/cancelled/changed work does not
advance that timestamp. It records past snapshot completion, never permanent full coverage.

Settings prevents overlapping backup/rebuild starts and rechecks rebuild ownership on SAF result
delivery. Expanded content retains root inset ownership and a single scrollable LazyColumn.
Process death discards transient run progress. Durable resume/startup sweep and damaged/storage
recovery remain the separate `index-rebuild-and-resilience` contract. No schema/model change.

Manual rebuild finalization and Cancel share an atomic admission boundary after final snapshot
validation. A prior Cancel preserves the previous full marker. Once completion wins, its manifest
commit runs non-cancellably without holding the admission monitor across IO; later Cancel cannot
relabel committed work CANCELLED. Commit exceptions still produce a typed FAILED run.

## Offline inference verification (2026-11-18)

App-owned HTTP remains confined to explicit model download via ModelPackHttpClient. A debug-only attempt observer runs before HttpURLConnection access; release is a no-op with no capture state. Default architecture/positive-negative HTTP tests guard this boundary and the existing MediaPipe CCT/logger exclusions remain intact.

scripts/verify-offline-inference.ps1 is an opt-in host runner with explicit serial/modes/log directory, verified airplane/WiFi/data/default-network state and finally restoration. It runs disposable instrumented processes. An explicitly opted-in x86_64 NDK task packages a seccomp JNI library only in androidTest, never the app debug/release APK and never required by default build tasks. The filter is irreversible per process, requires TSYNC success and positive controls; the runner distinguishes expected SIGSYS from ordinary crashes and rejects skipped/unexecuted real modes. Review the spec for exact invocation/build options and PROGRESS for raw evidence.

The audited guard covers native Internet calls and inherited socket descriptors, with only a protected connected logdw descriptor allowance. SecureRandom/UUID platform prewarm avoids late local entropy initialization, without warming AI runtimes. This is bounded proof for the actual x86_64 runtimes/dependency graph and test window, not protection against arbitrary unreviewed Binder brokers or all future Android code. Source/dependency checks complement rather than replace actual real-runtime proof. Semantics, output language and final physical-phone acceptance remain separate gates.
## Index recovery and failure boundaries

Application startup requests one asynchronous IO recovery pass. Import completion and successful embedding setup request further conflated passes; recovery does not observe its own writes or retry indefinitely. The pass locally re-hashes installed packs through the downloader mutex, audits current chunk identity/content/version and finite vector coverage, and reuses the shared chunk/embedding stages. Missing models still allow model-free chunk repair; no recovery download is made.

The shared domain IndexMutationGate serializes replacement imports and index stages. Per-note revision checks prevent stale recovery snapshots winning over edits. Before any production index stage publishes replacement markers, IndexVersionGuard persists STALE on every old INDEXED active note under the shared stage lock. If invalidation fails or dies midway, no new stage runs and old markers remain. After one stage publishes current markers, unrepaired rows remain durably STALE across restart. The recovery snapshot uses the same guard, so competing workers cannot hide old vectors before startup auditing. Healthy current notes are retained. Native models remain unloaded until a note really needs embedding.

An app-private fsynced intent file precedes explicit full rebuild mutations. A new process may repeat the finite full snapshot after interruption; this avoids relying on a partially written cursor. Successful full commit/no-work or explicit Cancel clears intent. Process-scope cancellation and failed runs retain it for a later launch/setup trigger. Settings retains existing progress/retry/cancel; lastFullIndexAt still requires the unchanged complete snapshot. Failed checkpoint or state writes are contained, including secondary failure markers.

This repairs disposable derived rows and incompatible version markers, not an unreadable primary ObjectBox database or arbitrary physical HNSW corruption. Exhausted storage may prevent even recording a failure: notes already committed remain available, while a later launch or explicit retry after freeing space performs recovery.

## Accessibility review boundary

The debug-only AccessibilityReviewActivity hosts deterministic, in-memory states of the seven retained MVP composables for human screen-reader review. It is explicitly launchable in debug, accepts no input data, and has no repository, model or download dependencies. It is absent from release. Its simulated actions do not certify persistence or model behavior.

Instrumented accessibility checks use Compose's Accessibility Test Framework integration with default root checks and no broad suppression. Debug uses Guava31.1-android because ATF's buildOrThrow call is incompatible with the older Guava supplied by MediaPipe in the app classloader; release retains its dependency graph. Automated checks and constrained screenshot previews supplement the separate required manual TalkBack listening gate.
## Bounded generation qualification branch findings

No candidate was selected; productionpins/runtime remain unchanged. Working-branch summary-v3 separates JSON data/instructions and measures escaped input budgets before word-boundary-safe mapping. Retry captures rendered UI language at execution. These mechanical repairs are self-verified only; failed model semantics and original feature acceptance remain unresolved. Detailed bounded matrix: docs/artifacts/generation-model-qualification/evaluation.md.

## Current integrated generation configuration (2026-11-21)

Gemma4 E2B IT standard artifact is integrated in the feature branch with immutable official source, exact2,588,147,712bytes/SHA256181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c and Apache License2.0. EmbeddingGemma183,816,181bytes and its Gemma Terms acceptance remain unchanged. Runtime staysLiteRT-LM0.19.1CPU; generation uses deterministictemperature0 and source-isolatedsummary-v3 JSON/budget/word-boundary handling. Prior no-selection/size/hosting claims above describe historical stages and are superseded for current integration.

The new frozen same-language-v1 physical candidate and actualproduction-Hilt outputs pass individually reviewedEN/ES facts, contextual refusal and S1-S4source isolation. Old cross-language failures are retained as best-effort limitations; no translation or mixed-language guarantee is inferred. Final independent acceptance, downstream explicit Settings language/guidance, original language/grounding revalidation and final physical MVP gate remain separate.

Combined installed bytes2,771,963,893 (~2.77GB decimal). The6GBfree advisory covers normal partial-to-final rename plus worst-case simultaneous LLMpartial/tmp copy, embedding and64MiBmargin (~5.43GB). Runtime storage preflight remains remainingbytes+64MiB, not a new mandatory6GBthreshold. Existing old-model metadata safely fails pin matching; startup verification/setup can adopt a matching newfinal file by size/hash or expose re-download, without deleting personal notes or the historical model file.
Language preference selection serializes writes through AppLanguageSelection. Only the persisted store drives visible locale; IOException becomes localized retry feedback without changing the last selected language. Coroutine cancellation is not treated as persistence failure.
