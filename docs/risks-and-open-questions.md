# Risks and Open Questions

## Blocking Next Phase

### Language Model Performance on the Reference Device
Gemma 3 1B IT INT4 QAT is the selected model, but its real latency, memory, thermal behavior, and Spanish/English quality on the Redmi Note 8 Pro are unproven. Benchmark it before implementing AI features; Qwen3-0.6B is the fallback if it fails.

### GPU/OpenCL Support on the Reference Device
The Mali-G76 MP4 may not expose the OpenCL path expected by the LiteRT-LM GPU backend. CPU fallback must be validated, and the performance targets must be rechecked if CPU-only is the only viable path.

### Lexical Retrieval Quality Without BM25
ObjectBox has no full-text search or BM25. The custom Kotlin lexical scorer must be good enough to support hybrid retrieval in Spanish and English. If it is not, the next step is a SQLite FTS5 sidecar, which adds a second database and synchronization complexity.

### ObjectBox Beta License Review
ObjectBox's published terms are an ObjectBox Beta License, not Apache 2.0. The course prototype can
use it, but public distribution or open-sourcing requires a license review of the exact version. This
is independent of the model-hosting question, which is now resolved below.

## Implementation-Time Questions

- HNSW parameters (`neighborsPerNode`, `indexingSearchCount`, vector cache size) and measured recall@k.
- Lexical scorer algorithm: tokenization, stopwords, stemming, title boost, length normalization, and candidate generation.
- Whether the lexical scorer is good enough or a SQLite FTS5 sidecar is needed.
- Context budget: 2,048 tokens with the 529 MB build versus a larger 4k variant.
- MediaPipe Text Embedder formatting, L2 normalization, and float output for HNSW.
- ObjectBox license review (the schema question is resolved; see below).
- Exact Hilt version and compatibility with LiteRT-LM metadata; whether to use Hilt or Koin.
- How AI Readiness is surfaced on the home screen without adding noise.
- Whether the initial full index requires charging or only a non-low battery.
- Reindex policy when the embedding model or chunking version changes.
- Localization fallback behavior and the default language for first launch.
- Baseline Profiles and Macrobenchmark setup for startup and frame timing.

## Resolved

- ObjectBox schema: resolved by `objectbox-domain-storage`. Ten entities, the explicit `NoteTag`
  join, string-named enums, `LongArray`/`FloatArray` properties, and the 768-dimension COSINE HNSW
  annotation are in place. `app/objectbox-models/default.json` is committed as the schema baseline and
  must not be hand-edited; generated `MyObjectBox.java` holds the HNSW dimensions/distance. Future
  schema changes go through entity annotations only.
- Note/tag/chunk storage and the note-tag relation: resolved by `objectbox-domain-storage`, including
  transactional purge, tag delete, chunk replacement, and case-insensitive tag identity. The
  note-editing and tag workflow questions (undo duration, autosave, filtering UX) are resolved by
  `note-editor-crud` and `tag-management-and-filtering` below.
- Navigation library: Navigation 3 `1.0.1`, not Navigation Compose. `app-navigation-shell` ships the
  multi-back-stack shell on it (one back stack per top-level route, decorated entries, exit through
  home) and is covered by `AppNavigationTest`. See `ARCHITECTURE.md` and `docs/technical-discovery.md`.
- Screenshot testing tool: Compose Preview Screenshot Testing through an AGP `9.5.1` test suite,
  engine `0.0.1-alpha17`, debug variant, references in
  `app/src/screenshotTestDefaultDebug/reference/`. Paparazzi/Roborazzi were not needed. The suite is
  covered by `testDebugScreenshotTestDefaultTestSuite` in the verification path.
- Markdown rendering: resolved by `note-editor-crud` with a small in-house block/inline parser and
  Compose renderer. The supported subset is headings, bold, italic, lists, read-only checklists,
  links as styled text, inline code and fenced code; the preview is read-only and no Markdown
  library was added. Nested lists, tables, images, HTML and interactive checkboxes stay out of scope.
- Delete undo: resolved by `note-editor-crud` as a session-scoped 5-second window owned by
  `NotesViewModel` (soft delete, restore on Undo, purge on expiry or dismiss). There is no trash
  screen, only one pending delete, and leftover soft deletes are purged on the next start.
- Autosave: resolved by `note-editor-crud` as a 500 ms debounce with single-flight saves and an
  explicit flush on top-bar back, system back and `ON_STOP`. Process death can lose the current
  debounce; zero-loss autosave is not claimed.
- Tag organization and filtering UX: resolved by `tag-management-and-filtering`. Tags are added and
  removed in the editor (`TagRepository.getOrCreate` keeps case-insensitive identity and the first
  spelling), cards show up to three tag labels plus `+N`, and the Notes list offers only tags used by
  active notes as filters. Multiple filters combine with AND over tag ids. The selection is
  session-scoped `NotesViewModel` state: it survives in-app navigation and activity recreation and
  resets on process death. Accepted residual risks: a note purge leaves stale note-tag links until
  the next tag write (the pure list builder hides them), a crash between `getOrCreate` and `add` can
  leave an unused tag row (hidden from filters), and a tag write in flight on process death can be
  lost even though back/`ON_STOP` flushes wait for it.
- Backup contract: resolved by `export-import-backup`. Version 1 uses a fixed `backup.json` entry in a
  ZIP, validates before one transaction, upserts same-device IDs, keeps unrelated records, and omits
  rebuildable index/model data. Imported notes are marked `NOT_INDEXED`; a later indexing feature must
  consume that state. AI source excerpts/title snapshots remain portable while chunk IDs are cleared.
- Fresh-install restore: ObjectBox rejects archived IDs at or above its internal sequence, so import
  reserves the sequence with disposable rows inside the same transaction. Archived IDs are capped at
  1,000,000 to bound the reservation on tampered or hand-edited archives; a real same-device backup
  stays far below that. A future archive version could drop the cap by storing a sequence hint.
- Chunk size and overlap: resolved for the chunk stage by `note-chunking-and-index-state`.
  `NoteChunker` version 1 uses paragraph/sentence units, a 250-word cap, a 150-word target, and about
  15% overlap (unit boundary preferred, word boundary fallback), with exact UTF-16 offsets and
  SHA-256 hashes. Changing the values requires a `CHUNKER_VERSION` bump and a rebuild; bilingual
  tuning remains a later evaluation task, not an open design question.
- Index-state second writer: resolved by the body-guarded compare-and-set
  `NoteRepository.setIndexStateIfBodyUnchanged`. The indexer never writes `NoteEntity` directly, and
  an editor save during a pass leaves the editor's `STALE` state intact. The chunk stage writes only
  `INDEXING`, `CHUNKED`, `NOT_INDEXED`, or `FAILED`; `INDEXED` remains owned by `embedding-pipeline`.
- Model hosting, pinned release, and license notice: resolved by `model-pack-download` (extension).
  The two packs are hosted in the project-controlled public GitHub Release `model-packs-v1` in
  `Juan-P-L/Thoughts-model-packs`; `PinnedModelPacks.PRODUCTION` is fully pinned to the verified
  hosted bytes (`gemma3-1b-it-int4.litertlm`, 584,417,280 bytes,
  `1325ae36...bba98be`; `embeddinggemma-300M_seq512_mixed-precision.tflite`, 179,132,472 bytes,
  `ad09e815...32e121a`) and the embedding pack uses `ModelPackFormat.TFLITE`. The owner accepted the
  Gemma Terms of Use for this repository and release; `model-packs/NOTICE.txt` carries the required
  notice verbatim plus source attribution and `model-packs/GEMMA_TERMS.md` the terms. No model file is
  packaged in the APK. `ai-readiness-states` now ships the same notice sentence as a non-translatable
  string, a browser link to the terms, and the explicit acceptance required before the first download.
- Model-pack download: resolved by `model-pack-download`. The engine downloads over HTTPS through
  an injectable port to an app-private `models/` directory, resumes from the `.part` file with HTTP
  Range, preflights storage with a 64 MiB margin, retries transient failures with backoff, verifies
  exact size and streaming SHA-256, and installs atomically. The pins are now verified against the
  hosted release, so the download path is no longer blocked by blank manifest values. Corrupt
  transfers delete the partial, cancelled transfers keep it, and notes are never touched.
  `ai-readiness-states` owns the trigger, progress, retry, cancel, license acceptance, and
  application-scoped session; there is still no background worker. The opt-in
  `RealModelPackDownloadTest` re-confirms the hosted bytes before commit; the default suite never
  downloads.

## Later / Not MVP

- Cloud sync, backup, multi-device continuity, and accounts.
- Collaboration, sharing, comments, and multi-user permissions.
- Voice input, audio notes, images, OCR, vision, and file attachments.
- Rich-text WYSIWYG, block editor, folders, plugins, note version history, and trash.
- Editor AI actions (rewrite, continue, improve) and automatic title/tag suggestions.
- Web, desktop, iOS, tablet-first and foldable-optimized layouts.
- Custom model import UI, model training, and fine-tuning.
- Analytics, telemetry, and cloud crash reporting.
- Persisted Ask AI sessions and cross-session memory.
- Model pack updates and in-app update checks.
- Export to PDF, DOCX, or third-party note formats.

## Assumptions

- One person uses one device; there are no accounts or shared resources.
- A one-time model download of about 0.7 GB is acceptable; about 1.5 GB free is recommended during download and verification.
- Gemma 3 1B IT INT4 QAT fits in 6 GB of RAM with the app and EmbeddingGemma 300M, using CPU or GPU.
- The 529 MB Gemma build uses a 2,048-token KV cache; the MVP designs prompts for 2k, not 4k.
- EmbeddingGemma 300M through MediaPipe Text Embedder is sufficient for Spanish/English retrieval.
- ObjectBox HNSW plus a Kotlin lexical scorer provides acceptable hybrid retrieval; if not, a SQLite FTS5 sidecar is the fallback.
- The MVP target scale is up to 2,000 notes and 10,000 chunks; beyond that, performance needs a new assessment.
- The reference device can run the selected model without OOM or sustained thermal throttling that breaks the experience.
- Spanish and English are sufficient for the MVP; other languages can be added later without changing the domain model.
- The visual direction from the Stitch concepts is inspiration only; fictional cloud, Gemini, and sync claims are not requirements.

## Risks

### Model Quality in Spanish
A small model may produce shallow summaries, mix languages, or ignore grounding instructions. Mitigation: benchmark Gemma 3 1B against Qwen3-0.6B, tune prompts, use low temperature for grounded tasks, and keep the "insufficient information" path.

### Latency and Thermal Throttling
Long generations on a mid-range device may take too long, heat the device, and drain the battery. Mitigation: cap output length, stream tokens, support cancellation, benchmark on the reference device, and consider CPU/GPU trade-offs.

### Hallucinations and Trust
Even with grounding, the model can invent details. Mitigation: strict context-only prompts, sources on demand, a clear "generated by AI" badge, and an explicit refusal when retrieval is weak.

### Download Abandonment
A download of about 0.7 GB is still a commitment. Mitigation: the setup UI must show size and license
up front, Notes-Only Mode stays available, and the engine resumes from the partial with HTTP Range,
verifies size and SHA-256, and retries transient failures with backoff. The caller owns the
coroutine; progress while the app is gone is a later slice.

### Model Download Has No Background Lifecycle
There is no WorkManager, foreground service, or notification. The `ai-readiness-states`
`ModelSetupCoordinator` now owns the trigger and session lifetime on the application scope, so a
download survives leaving the setup screen but not process death. A killed process is recovered on
the next setup visit because the `.part` file and Range resume are on disk, but the user gets no
background progress or completion signal. `index-rebuild-and-resilience` or a later slice must decide
whether to add background execution.

### Engine Warm-Up Still Is Only a Handshake
`AiEngineWarmup` still validates the installed row against the compiled pin and reaches `Warm`
without reading model bytes and without initializing the LiteRT-LM engine. Summarize now performs the
first real load lazily behind `LlmEngine`, so the visible warm-up can say `Warm` before a multi-second
model load starts. It also does not prove load latency or memory behavior. A later slice should bind
the warm-up to the real loader, keep the visible `Cold -> Warming -> Warm | Failed` contract, and
benchmark the reference device; until then the first-token time includes the load and is covered by
the opt-in real-device test rather than a product promise.

### Summarize Latency and Quality Are Unmeasured on the Reference Device
The summarize session, budget, map-reduce and save flow are covered by fake-engine JVM tests and
screenshots, but the real Gemma load/generation was not exercised in this worktree because no
device/emulator and pinned model file were available. CPU-only first-token and full-summary latency,
peak memory, thermal behavior, and Spanish/English summary quality remain unproven. Mitigation: the
opt-in `RealSummaryDeviceTest` records `first_token_ms`/`elapsed_ms` without note text, the UI shows
preparing and supports Stop, and the budget keeps whole-note map groups plus bounded reduce levels.
Run that test on the reference device before treating latency or quality as validated.

### Map-Reduce Can Lose Detail or Produce Uneven Summaries
Long selections are summarized in groups and reduced up to three levels before the streamed final
synthesis. This controls context size but can drop detail, repeat points, or make the final summary
depend on intermediate quality. Mitigation: keep note titles and per-note provenance, cap the number
of reduce rounds, treat map failures as fatal instead of silently skipping sources, and keep the
localized prompt templates versioned (`summary-v1`) so quality changes are attributable.

### Product READY Needs the Embedding Pipeline
No writer currently seeds `embeddingModelId` or `hnswIndexVersion`, so both packs can be installed
while the product state remains `DEGRADED` and Ask stays blocked by the index. This is the accepted
capability-aware reading; `embedding-pipeline` must write those markers. The copy says "partly ready"
and must not present this as an error. Instrumented and screenshot coverage seeds the markers to prove
the `READY` state is reachable.

### Metered Networks and License Acceptance
The setup UI recommends keeping 1.5 GB free and implies a one-time download but cannot detect Wi-Fi
or a metered connection; no `ACCESS_NETWORK_STATE` permission is added and the engine enforces no
network constraint. License acceptance is local and irreversible in-app; it is cleared only by
uninstall or clearing app data, and a future terms revision would need a versioned acceptance key.
The terms link opens the platform browser, so a device with no handler silently does nothing (the URL
stays in the notice text).

### Tests Must Never Start a Real Download or Model
Instrumented setup tests assert the enabled/disabled download button state but never tap the enabled
action, and `clearAiSetup()` resets packs, acceptance, and the index manifest in `@Before`/`@After`.
Any future test that needs session progress must inject a fake `ModelSetup`; the default unit suite and
the device suite must stay offline. The summarize suite uses a fake selection generator and never
loads the real LLM; `RealSummaryDeviceTest` is the sole opt-in exception and gate-checks its argument
and pinned file before touching the engine.

### Storage Pressure
Model packs plus ObjectBox data plus exports can exhaust storage on a 6 GB device. Mitigation: the
download preflights the remaining bytes plus a 64 MiB safety margin before any network call, blocks
unsafe downloads without writing, shows usage in Settings later, and never bundles models in the APK.
`File.getUsableSpace()` is advisory and can race with other writers, so write/verify failures are
still reported as `FAILED`. External app storage may be unavailable; the fallback is internal storage,
which may have less free space.

### Model Download Without ETag or If-Range
Resume validates only the file length and the final SHA-256. If the hosted object changes between
sessions, the old partial is completed with new bytes and deleted as `CORRUPT`; this is safe but can
force a full re-download. Mitigation: keep the release pin immutable and re-download once to confirm
the digest before publishing. ETag/If-Range support is a later enhancement, not a correctness need.

### Index Drift and Corruption
Edits, imports, model changes, or process kills can leave stale or partial indexes. Mitigation: content hashes, atomic chunk replacement, index manifest versions, explicit rebuild, and retrieval that tolerates missing chunks.

### Interrupted Chunk Indexing Has No Recovery Sweep
Chunking runs in-process on an application coroutine scope. A kill after the `INDEXING` write but
before `CHUNKED` can leave a note `INDEXING`; a kill before the scheduled pass runs leaves it
`STALE`; an imported note stays `NOT_INDEXED`. This slice has no startup sweep and no automatic
retry, so those notes are only reindexed on their next edit. Mitigation for the slice: the note stays
usable, state is honest, the editor schedules a pass after every successful changed save, and the
body-guarded compare-and-set prevents an old pass from overwriting a newer save.
`index-rebuild-and-resilience` must add the startup recovery sweep (or a WorkManager enqueue) before
claiming automatic recovery; `embedding-pipeline` must consume `CHUNKED` notes and re-use the
`ReindexScheduler` seam.

### Background Work Restrictions
Android may defer or kill indexing work. Mitigation: WorkManager with retries, incremental indexing, a visible index state, and an explicit reindex action.

### GPU Driver Variability
OpenCL support and performance vary by OEM and driver. Mitigation: CPU default or automatic fallback, runtime capability checks, and no GPU-only features.

### Model License and Availability
Model files or URLs can change, and licenses may restrict redistribution or commercial use. Mitigation: pin revisions, store the license in the manifest, keep the model out of the APK, and record attribution.

### Third-Party Model Redistribution and License
The public `model-packs-v1` release redistributes unmodified LiteRT Community Gemma 3 1B and
EmbeddingGemma 300M artifacts. The owner accepted the Gemma Terms of Use for this project, and
`model-packs/NOTICE.txt` (verbatim required notice plus source attribution) and
`model-packs/GEMMA_TERMS.md` are shipped. Any change of repository visibility, distribution channel,
or commercial use requires a fresh license review, including the Gemma Terms use restrictions.
Mitigation: keep the notice sentence byte-exact, do not paraphrase the terms, never bundle the model
files in the APK, and gate the first download behind the `ai-readiness-states` acceptance UI.

### ObjectBox License
ObjectBox's published terms are an ObjectBox Beta License, not Apache 2.0. The course prototype can use it, but public distribution or open-sourcing requires a license review of the exact version.

### ObjectBox Codegen and Host-Native Test Library
ObjectBox 5.4.2 codegen runs through `com.android.legacy-kapt`, which requires
`org.gradle.configuration-cache=false`. The plugin also copies a host native library into `app/`
(`objectbox-jni-windows-x64.dll` on Windows) for local JVM tests; it is regenerated per machine and
git-ignored, so a fresh checkout must run a Gradle task once before the ObjectBox JVM tests can
execute. If ObjectBox 6.x/KSP or a newer AGP removes legacy-kapt, a migration slice is required.
HNSW dimensions/distance live in generated `MyObjectBox.java`, not the model JSON, so reviewers must
inspect generated code for that evidence.

### Lexical Retrieval Without FTS
ObjectBox has no BM25 or full-text index. A custom scorer may miss exact names, dates, or multi-word phrases. Mitigation: build a bilingual evaluation set, measure recall, and keep the SQLite FTS5 sidecar as a documented fallback.

Home search now uses a separate deterministic title/body matcher for ordinary note lookup. It is
intentionally simple and is not evidence that the later BM25-lite Ask AI scorer meets retrieval
quality targets; keep the retrieval evaluation and FTS5 fallback open.

### Home Search Rescoring Runs on the Main Thread
Every query change re-tokenizes and rescores the whole active-note snapshot synchronously inside the
`NotesViewModel` combine collector on the main dispatcher. This is fine for the MVP's small libraries,
but keystrokes can become janky as note count and body length grow (the eventual target is up to 2,000
notes). Mitigation: keep the matcher pure, and if profiling shows main-thread cost, move mapping to
`Dispatchers.Default`, debounce the query, or cache normalized tokens per note revision. Do not add a
persistent search index for this lexical Home search until measured.

### HNSW Approximation
HNSW is approximate; recall depends on parameters and data distribution. Mitigation: measure recall@k, tune `neighborsPerNode` and `indexingSearchCount`, and keep a brute-force fallback for small libraries or debugging.

### Two Native AI Runtimes
LiteRT-LM and MediaPipe Text Embedder are separate native stacks. Mitigation: isolate each behind an interface, initialize off the main thread, and test their coexistence on the reference device.

### MediaPipe Pulls a Telemetry Transport Stack
`com.google.mediapipe:tasks-text` brings in `com.google.android.datatransport:transport-runtime`/`transport-backend-cct` and `com.google.firebase:firebase-encoders`. That is a telemetry-capable stack in an app that promises no analytics and no telemetry.
Mitigation: `model-pack-download` reintroduced `android.permission.INTERNET` for the one-time model
download and excluded `com.google.android.datatransport:transport-backend-cct`, the only
network-capable upload backend, in `app/build.gradle.kts`. `transport-runtime` remains for MediaPipe
linking; its residual scheduling classes are present in the merged manifest, but no upload backend
exists on the runtime classpath. `dependencyInsight` reports no CCT backend in
`debugRuntimeClasspath`. This slice does not prove that every MediaPipe event is never emitted; it
proves the upload backend is absent.
Do not re-add the backend to make MediaPipe run; revalidate embedding initialization in
`embedding-pipeline` and prefer fixing the consumer over restoring telemetry.

### Autosave Process-Death Window
Autosave debounces for 500 ms, so a process kill inside that window loses the most recent keystrokes.
Mitigation: flush on top-bar back, system back and `ON_STOP`, keep the text in memory on save failure,
and document the limit instead of claiming zero-loss autosave. A future slice may persist a draft on
every keystroke.

### Transform Selection Is Session-Scoped and Unfiltered
The Transform selection and preset live in the Transform `NavEntry` ViewModel, so they survive tab
switches, the prompt push/pop and activity recreation but reset on process death. The picker also
lists every active note and deliberately does not reuse the Notes tab's search query or tag filters,
so a large library cannot be narrowed there. Mitigation: document the limit, keep the handoff to ids
only so it stays bundle-small, and treat filtered selection as a follow-up rather than duplicating
the Home search/filter UI.

### Summarize Is the Only Implemented Transform Preset
`TransformPrompt` now owns summarize: source resolution, one AI job, streaming, an in-memory preview,
and the transactional save. The picker still offers `key_insights`, `action_items`, `timeline` and
`generate_note`, but those routes deliberately show a localized not-available state, start no job and
save nothing. The carried source ids can still go stale between selection and prompt load, so the
session drops missing/deleted/non-blank ids and shows an empty state instead of sending them to the
model. Mitigation: keep summarize logic out of the selection screen, and let `transform-presets` add
the remaining prompts behind the same job/result model without changing the save contract.

### Reactive Note Observation Assumes One Writer
`observeActive()` invalidates through a revision counter bumped only by `NoteRepositoryImpl`. A
second writer path (import, AI job, background worker) that bypasses the repository would leave the
list stale. Mitigation: keep note writes behind the repository; if another writer appears, move to
ObjectBox `Query.subscribe()` or a shared invalidation channel.

### System Back and NavDisplay Ownership
The shell's `NavDisplay(onBack = ...)` owns global back dispatch, so the editor intercepts its own
back with a `BackHandler` that flushes before popping. A change to the shell's back handling could
bypass the flush. Mitigation: keep the editor's `BackHandler` inside `NoteEditorRoute` and cover both
top-bar back and system back in tests.

### Data Loss Without Cloud Backup
The app is local-only; a lost device or cleared data loses notes unless the user exported. The in-app
backup is a plain ZIP in a user-chosen location, not an encrypted or synchronized copy. Mitigation:
make export/import visible in Settings and describe that the user controls where the archive is stored.

### Scope Creep
The Stitch concepts suggest voice, images, sync, and editor AI actions that are not in the MVP. Mitigation: keep the non-goals explicit and review new requests against the vertical slice.

## Research Tasks

1. Benchmark Gemma 3 1B IT INT4 QAT and Qwen3-0.6B: first token, tokens/s, full summary/answer time, peak RAM, thermal behavior, and Spanish/English quality on the reference device.
2. Benchmark EmbeddingGemma 300M in MediaPipe Text Embedder: embedding latency, memory, 512-token behavior, and retrieval quality in Spanish and English.
3. Create a bilingual evaluation set of 20-30 questions with expected source notes; measure recall@k, source precision, and groundedness for lexical-only, semantic-only, and hybrid retrieval.
4. Prototype the Kotlin lexical scorer and measure its quality; decide whether a SQLite FTS5 sidecar is needed.
5. Tune ObjectBox HNSW parameters and measure recall, latency, and memory.
6. Verify MediaPipe Text Embedder query/document formatting and L2 normalization.
7. Validate the model download engine on the reference device against the verified `model-packs-v1` pins: resume, checksum, storage preflight, app-kill recovery, and both production URLs. The opt-in `RealModelPackDownloadTest` already re-confirms the hosted sizes and SHA-256 on a workstation.
8. Test incremental and full indexing under WorkManager constraints, including Doze and low battery.
9. Measure ObjectBox database and HNSW index size for 2,000 notes and 10,000 chunks.
10. Test CPU versus GPU inference and confirm the Mali-G76 OpenCL path or the CPU fallback.
11. Run a thermal and battery test for repeated summaries and Ask AI sessions.
12. Tune Spanish and English prompt templates for grounding, refusal, and output length.
13. Validate export/import round-trip with tags, timestamps, and generated-note provenance.
14. Review the ObjectBox Beta License and re-review the accepted Gemma/EmbeddingGemma terms if repository visibility, distribution channel, or commercial use changes; the current notice and terms are shipped under `model-packs/`.
