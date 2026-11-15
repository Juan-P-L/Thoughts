# Feature Implementation Spec: Embed chunks with EmbeddingGemma

## Source Feature

- `id`: `embedding-pipeline`
- `area`: `indexing`
- `depends_on`: `objectbox-domain-storage`, `model-pack-download`, `ai-readiness-states`, `note-chunking-and-index-state`
- `status`: `not_started` at planning time (all four prerequisites are `accepted`)
- `source`: `feature_list.json`

## Relevant Skills

- `feature-spec`, `feature-implementer`, `feature-validator` — plan, implement and validate this contract.
- `testing-setup` — JVM fakes, real-ObjectBox JVM suites, instrumented WorkManager checks and the opt-in real-model gate.
- `litert-runtime` — adjacent only: the MediaPipe Text Embedder wraps a `.tflite` graph, so its single-thread confinement, lazy creation, size checks and float-output rules apply. The app must **not** switch to the `CompiledModel` API in this slice.
- No skill exists for `com.google.mediapipe:tasks-text`, WorkManager indexing or ObjectBox HNSW. This spec is the authoritative local contract for those.

## Goal

Turn the chunk-only index into a usable retrieval index. After chunking produces `CHUNKED`, a WorkManager job loads the pinned EmbeddingGemma 300M `.tflite` through MediaPipe Text Embedder, embeds each chunk with the `RETRIEVAL_DOCUMENT` format and the note title, stores 768-dimensional float vectors in ObjectBox (and therefore in the existing COSINE HNSW index), writes the `embeddingModelId`/`hnswIndexVersion` markers, and only then marks the note `INDEXED`.

The slice also makes capability-aware Ask readiness reachable in a real install: once both packs are installed and one note has been embedded, `deriveAiReadiness(...)` must be able to return `READY` without test-only seeding. Inference stays offline, the excluded telemetry upload backend stays excluded, and default tests never load or download a model.

## Non-Goals

- HNSW nearest-neighbour queries, score fusion, retrieval thresholds, source mapping (`hnsw-semantic-retrieval`, `hybrid-ranking`).
- Lexical/BM25 metadata; `lexicalScorerVersion` stays `0` until `lexical-scorer`.
- Reindex settings, progress UI, diagnostics, a startup recovery sweep, retry buttons, or full rebuild (`index-rebuild-and-resilience`, `ai-settings-and-diagnostics`).
- Replacing `AiEngineWarmup`/`InstalledPackEngineWarmup` with a real model load, or changing the visible `Cold -> Warming -> Warm | Failed` contract.
- Any Connect/Ask UI change; no new screens, strings, screenshots or navigation.
- Bundling or downloading a model, changing model pins, adding `hilt-work`, `androidx.work:work-testing`, or restoring `transport-backend-cct`.
- ObjectBox schema changes; `EmbeddingEntity` already declares the 768-dim COSINE HNSW index.

## Job Story

When I have finished downloading the on-device models and my notes are already chunked,
I want the app to build the vector index in the background without me editing every note,
so that Ask AI becomes usable and my notes stay editable and responsive while it works.

## Users And Permissions

- Local device user: saving or editing a note eventually schedules embedding work; no account, permission, network or external service is involved. Interrupted work must never corrupt notes; drafts and note bodies must never be rewritten.
- Implementer/validator: default JVM and instrumented suites must stay offline and model-free; only the explicitly opted-in device test may load the pinned `.tflite` that is already in app-private storage.

## Acceptance Scenarios

### Scenario 1: A chunked note becomes indexed

Given an active note in `CHUNKED` whose embeddings are missing, the EMBEDDING pack `INSTALLED` and matching the pin, and 768-dimensional vectors available
When embedding work runs for that note
Then the note is written as `INDEXING`, one embedding per chunk is stored with `modelId = "embeddinggemma-300m"` and `dimensions = 768`, the manifest has non-blank `embeddingModelId` and `hnswIndexVersion > 0`, and the note ends `INDEXED`.

### Scenario 2: Document and query formatting are correct

Given the embedder port and the format mapping
When a `DOCUMENT` input is submitted
Then it carries `RETRIEVAL_DOCUMENT` plus the bounded note title; when a `QUERY` input is submitted it carries `RETRIEVAL_QUERY` with no title, and both map to the documented MediaPipe `TextFormatContext` task types.

### Scenario 3: The 512-token input limit is enforced

Given a chunk, title or query that is longer than the model budget
When the input is prepared
Then a conservative estimated token count including the document/query template stays at or below 512, the text is truncated at a word boundary without splitting a surrogate pair, and an input already inside the budget is passed through unchanged and deterministically.

### Scenario 4: Failure is honest and retryable

Given the embedder throws a non-cancellation error (missing or mismatched pack file, native failure, wrong-length or non-finite vector)
When embedding work runs
Then no partial `INDEXED` state is written, the note's body is untouched, the note is `FAILED` only while its body still matches, and the worker maps pack-unavailable failures to `Result.failure()` and transient failures to `Result.retry()` at most three attempts.

### Scenario 5: Cancellation stops without corrupting state

Given embedding work is running for a `CHUNKED` note
When the work is cancelled
Then the `CancellationException` is rethrown (never converted to `FAILED`), no `INDEXED` write happens, and the note stays `INDEXING` so a later run can resume it.

### Scenario 6: A newer save wins

Given embedding work read chunks for a body
When the note body changes before the index write completes
Then the body-guarded compare-and-set fails, the outcome is `SUPERSEDED`, the note is not `INDEXED`, and the editor's `STALE` state is preserved.

### Scenario 7: The embedding pack is missing

Given the EMBEDDING pack is absent, not `INSTALLED`, or does not match the pin
When a note save schedules embedding work
Then nothing is downloaded or loaded, the note is not `INDEXED`, notes stay usable, and the failure is visible only through normal WorkManager state.

### Scenario 8: Ask readiness becomes reachable

Given both packs `INSTALLED`, a chunked note, and no pre-seeded manifest markers
When the embedding work completes for that note
Then `deriveAiReadiness(packs, manifest)` reports `ask.isReady = true` and product `READY` without test-only seeding; the install path also enqueues one bounded backlog pass so notes chunked before the pack existed get embedded.

### Scenario 9: Opt-in real model check

Given the pinned `embeddinggemma-300M_seq512_mixed-precision.tflite` (179,132,472 bytes) is pushed into app-private storage and the runner argument is set
When the opt-in instrumented test runs
Then `TextEmbedder` loads that file, returns 768 finite floats for a document and for a query, and two identical inputs produce cosine similarity ≈ 1.0; the default suite skips the test before touching a file or the network.

## Repository Research

### Files Inspected

- `feature_list.json` — scope, verification items, and the resolved `embedding-pipeline` notes.
- `docs/specs/note-chunking-and-index-state.md` — `STALE -> INDEXING -> CHUNKED`, body-guarded CAS, “`INDEXED` is written by `embedding-pipeline` only”.
- `docs/specs/ai-readiness-states.md` — capability-aware readiness and the metadata-only warm-up this slice must keep.
- `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/domain-model.md`, `docs/risks-and-open-questions.md` — Cache/WorkManager split, EmbeddingGemma rules, interrupted-index risk.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/IndexNoteUseCase.kt` — the exact CAS/outcome pattern to extend (`SKIPPED`, `SUPERSEDED`, `FAILED`, rethrow cancellation).
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/InProcessReindexScheduler.kt` + `domain/index/ReindexScheduler.kt` — the seam to compose chunk-then-embed; the drain lambda type is `suspend (Long) -> Unit`.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/NoteChunker.kt` — `CHUNKER_VERSION = 1`, 150–250-word chunks, 15% overlap, Markdown preserved.
- `app/src/main/kotlin/com/thoughts/app/ai/di/IndexingModule.kt` — `@ApplicationScope` provider and scheduler binding.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/{NoteRepository,ChunkRepository,EmbeddingRepository,IndexManifestRepository,ModelPackRepository}.kt` and `app/src/main/kotlin/com/thoughts/app/data/repository/*Impl.kt` — CAS, transactional chunk replacement (which also deletes that note's embeddings), per-`(chunkId, modelId)` upsert, single manifest row.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/EmbeddingEntity.kt`, `data/objectbox/mapper/EmbeddingMapper.kt` — `@HnswIndex(dimensions = 768, COSINE)` and the 768/null-vector validation.
- `app/src/main/kotlin/com/thoughts/app/domain/model/{Note,Chunk,Embedding,IndexManifest}.kt` — `IndexState`, chunk fields, manifest markers.
- `app/src/main/kotlin/com/thoughts/app/domain/setup/AiReadiness.kt` — Ask needs both packs plus non-blank `embeddingModelId` and `hnswIndexVersion > 0`.
- `app/src/main/kotlin/com/thoughts/app/ai/setup/{ModelSetupCoordinator,InstalledPackEngineWarmup}.kt` — LLM-then-EMBEDDING session and the metadata-only warm-up.
- `app/src/main/kotlin/com/thoughts/app/ai/inference/LiteRtLmEngine.kt` — adapter pattern to mirror (single-thread daemon executor, `Mutex`, pin/row/file-size checks, lazy load, no note text in logs).
- `app/src/main/kotlin/com/thoughts/app/ai/download/{PinnedModelPacks,ModelPackFileStore}.kt` — embedding pin `embeddinggemma-300m`, file name, size, SHA-256, `finalPath(fileName)`.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/{AiTestEntryPoint,AiSetupTest}.kt`, `app/src/androidTest/kotlin/com/thoughts/app/transform/RealSummaryDeviceTest.kt` — seeding/cleanup helpers and the opt-in runner-argument gate.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` — the production entry point instrumented tests must reuse.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/src/main/AndroidManifest.xml`, `app/src/main/kotlin/com/thoughts/app/ThoughtsApplication.kt` — `work-runtime-ktx` 2.12.0, `tasks-text` 1.2.2, the global `transport-backend-cct` exclusion, no WorkManager/Hilt-Worker configuration.

### Existing Patterns To Follow

- Every index-state write goes through `NoteRepository.setIndexStateIfBodyUnchanged`; nothing else may write state.
- Use cases never throw into the scheduler except `CancellationException`, and failures are recorded as `FAILED` only while the body is current.
- Adapters that own a native handle use one daemon single-thread executor plus a `Mutex`, load lazily, and validate the installed row against the compiled pin plus the on-disk size before loading.
- Instrumented tests reuse the production `AiEntryPoint`; androidTest-only `@EntryPoint`s are not registered in the app component. `clearAiSetup()`/`clearLibrary()` provide deterministic cleanup.
- Domain stays free of Android, ObjectBox, Hilt and runtime types; `feature/` never imports `ai/` or `data/`.
- Gradle through `bash scripts/gw.sh <tasks>` with redirected logs and an explicit timeout; schema guard `git diff --exit-code -- app/objectbox-models/default.json`.

### Current Gaps

- No embedder port/adapter, no formatter, no `INDEXED` writer, and no manifest marker writer exist.
- Nothing consumes `CHUNKED`; the scheduler stops at the chunk stage.
- WorkManager is a declared dependency with zero production usage, no Hilt-Worker wiring and no `work-testing` artifact.
- Ask readiness is unreachable in production because no code writes the index markers.

## Semantic Conflict Resolution

`docs/domain-model.md` describes `INDEXED` as “chunks, embeddings and lexical metadata are current”, but the accepted sequencing gives the `INDEXED` transition to this feature while `lexical-scorer` is still `not_started`. Resolve it explicitly rather than silently weakening the state:

- This slice writes `INDEXED` meaning **chunks and embeddings are current**. `IndexState.INDEXED`'s KDoc and `docs/domain-model.md` must be updated to say that lexical metadata is current once `lexicalScorerVersion > 0`, and that a later lexical pass bumps that version instead of redefining `INDEXED`.
- `lexicalScorerVersion` is written as `0` (or the existing value) and must not be invented.
- `lastFullIndexAt` stays reserved for a full rebuild; only `lastIndexedNoteAt` moves here.
- Product `READY` can therefore be reported while some notes are still `CHUNKED`; retrieval must tolerate notes without embeddings. This is the accepted capability-aware contract, not a new gate.

## Technical Approach

1. **Port** (`domain/embedding`): `EmbeddingRole { DOCUMENT, QUERY }`, `EmbeddingInput(role, title, text)`, `interface TextEmbedder { suspend fun embed(input: EmbeddingInput): FloatArray }`, `EmbeddingUnavailableException`, and the single-sourced constants `EMBEDDING_MODEL_ID`/`EMBEDDING_DIMENSIONS` (768). The 768/finite validation lives in the adapter; the port only promises “768 finite floats or throw”.
2. **Formatter** (`ai/embedding/EmbeddingInputFormatter`): pure Kotlin. Trims ends (never rewrites inner text, so Markdown and offsets are irrelevant here), then enforces `MAX_MODEL_TOKENS = 512` with a conservative estimate `ceil(codePoints / 3)` plus a fixed template reserve, and a separate title reserve and `TITLE_MAX_CHARS`. Truncation happens at the last whitespace boundary that fits, never inside a surrogate pair; an in-budget input is returned byte-for-byte. Document/query reserves differ (`title: … | text: …` vs `task: search result | query: …`). This is the only place the 512-token limit is enforced.
3. **Adapter** (`ai/embedding/MediaPipeTextEmbedder`, `@Singleton`, implements `TextEmbedder`): one daemon single-thread executor (`"mediapipe-text-embedder"`) plus a load `Mutex`. Lazy load after `ModelPackRepository.getByRole(EMBEDDING)` is `INSTALLED`, `PinnedModelPack.matchesInstalled(row)`, and `File(finalPath(fileName))` exists with `length() == sizeBytes`. Options: `TextEmbedderOptions.builder().setBaseOptions(BaseOptions.builder().setModelAssetPath(path).build()).setQuantize(false).setL2Normalize(false)`; `TextEmbedder.createFromOptions(context, options)`. Inputs: `TextFormatContext.builder().setTaskType(TextFormatContext.EmbeddingType.RETRIEVAL_DOCUMENT).setTitle(title).build()` for documents and `.RETRIEVAL_QUERY` (no title) for queries; MediaPipe applies the template. Take `embed(text, formatContext).embeddingResult().embeddings().first().floatEmbedding()`, copy it, require size 768 and all-finite, else throw `EmbeddingUnavailableException`. Log only `embedder_load_ms`, `model_version` and vector counts — never note text.
4. **Runner** (`ai/indexing/EmbedNoteUseCase`, `@Singleton`): `EmbedOutcome { SKIPPED, INDEXED, SUPERSEDED, FAILED }`, `EmbedResult(outcome, chunkCount)`.
   - Skip (no write, no embed call) when the note is missing/soft-deleted/blank, or its state is not `CHUNKED`/`INDEXING`/`FAILED`. `FAILED` is accepted only so a WorkManager retry can make progress; the backlog scan still starts from `CHUNKED`/`INDEXING` only, so a permanently failing note is not retried forever.
   - Read `ChunkRepository.getForNote`; empty ⇒ `SKIPPED` with no state write (a `CHUNKED` note with no chunks is an invariant violation that the chunk stage or rebuild must repair, not something to fake as indexed).
   - CAS `INDEXING` with the current body; `null` ⇒ `SUPERSEDED`.
   - Embed every chunk in `ordinal` order as `DOCUMENT` with `note.title`; collect vectors in memory (per-note chunk count is small) so a failure writes nothing.
   - Re-read the note and chunks; if the body changed or the chunk ids/hashes differ, return `SUPERSEDED`.
   - Upsert embeddings with `modelId = EMBEDDING_MODEL_ID`, `dimensions = 768`, `createdAt = clock()`.
   - Upsert the manifest: `embeddingModelId = pinned EMBEDDING version`, `hnswIndexVersion = HNSW_INDEX_VERSION (1)`, `chunkingVersion = existing > 0 ? existing : NoteChunker.CHUNKER_VERSION`, `lexicalScorerVersion`/`lastFullIndexAt` preserved, `lastIndexedNoteAt = clock()`.
   - CAS `INDEXED`; `null` ⇒ `SUPERSEDED` (the chunk stage has already deleted the superseded embeddings transactionally, so stale rows self-heal).
   - `EmbeddingUnavailableException` and any other non-cancellation `Exception` ⇒ CAS `FAILED` while the body matches, then return `FAILED`; `CancellationException` is rethrown and leaves `INDEXING`.
5. **Scheduling** (`domain/index/EmbeddingScheduler { fun embedNote(noteId: Long); fun embedPending() }`, implemented in `ai/work/WorkManagerEmbeddingScheduler`): unique one-time work per note, name `embed-note-<id>`, `ExistingWorkPolicy.REPLACE` so a newer chunk set cancels an obsolete run; one unique backlog work named `embed-backlog` with `ExistingWorkPolicy.KEEP`. No constraints (deliberate: embedding is short and local; battery/storage constraints would make readiness conditional). Enqueue failures are swallowed — scheduling must never throw into the editor.
6. **Worker** (`ai/work/EmbeddingWorker`, plain `CoroutineWorker` + `@EntryPoint`, no `hilt-work`): resolves the runner, repositories and preconditions through `EntryPointAccessors.fromApplication`. With `KEY_NOTE_ID`: run the note and map `INDEXED`/`SKIPPED`/`SUPERSEDED` ⇒ `Result.success()`; `FAILED` from `EmbeddingUnavailableException` ⇒ `Result.failure()`; other `FAILED` ⇒ `Result.retry()` while `runAttemptCount < 3`, else `Result.failure()`; `CancellationException` propagates so WorkManager records `CANCELLED`. Without an id: bounded backlog — active notes whose state is `CHUNKED` or `INDEXING`, ordered by `updatedAt`, capped (`BACKLOG_LIMIT = 50`), sequential, stop on cancellation.
7. **Wiring**: `IndexingModule.provideReindexScheduler` becomes `InProcessReindexScheduler(scope) { id -> val result = indexNote(id); if (result.outcome == CHUNKED) embeddingScheduler.embedNote(id) }`. `ModelSetupCoordinator` injects `EmbeddingScheduler` and calls `embedPending()` after the EMBEDDING download returns `Installed`/`AlreadyInstalled`. A new `ai/di/EmbeddingModule` provides the formatter, adapter binding, use case and scheduler. `AiEntryPoint` exposes `textEmbedder()`/`embeddingScheduler()`/`embeddingRepository()` for instrumented tests.
8. **Unchanged**: `deriveAiReadiness`, `AiEngineWarmup`/`InstalledPackEngineWarmup`, ObjectBox entities, the schema, the download engine, all UI, and the `transport-backend-cct` exclusion.

Confirmed against the published MediaPipe guide: Android uses `TextFormatContext` + `TextFormatContext.EmbeddingType` (`RETRIEVAL_DOCUMENT` / `RETRIEVAL_QUERY`), `embed(text, formatContext)`, `l2Normalize` and `quantize` both default `false`, and the provided EmbeddingGemma artifact has a 512-token maximum sequence length. Verify the exact nested Kotlin type names (including the title setter) against the resolved `com.google.mediapipe:tasks-text:1.2.2` artifact before finalizing the adapter.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/embedding/TextEmbedder.kt` — create; port, roles, input, exception, 768/model-id constants.
- `app/src/main/kotlin/com/thoughts/app/domain/index/EmbeddingScheduler.kt` — create; note + backlog scheduling port.
- `app/src/main/kotlin/com/thoughts/app/ai/embedding/EmbeddingInputFormatter.kt` — create; pure 512-token budget/truncation.
- `app/src/main/kotlin/com/thoughts/app/ai/embedding/MediaPipeTextEmbedder.kt` — create; MediaPipe adapter.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/EmbedNoteUseCase.kt` — create; embedding stage runner and `INDEXED`/marker writer.
- `app/src/main/kotlin/com/thoughts/app/ai/work/EmbeddingWorkNames.kt`, `EmbeddingWorker.kt`, `WorkManagerEmbeddingScheduler.kt` — create; WorkManager adapter.
- `app/src/main/kotlin/com/thoughts/app/ai/di/EmbeddingModule.kt` — create; Hilt providers/bindings.
- `app/src/main/kotlin/com/thoughts/app/ai/di/IndexingModule.kt` — modify; compose chunk-then-embed in the scheduler lambda.
- `app/src/main/kotlin/com/thoughts/app/ai/setup/ModelSetupCoordinator.kt` — modify; backlog trigger after the embedding pack installs.
- `app/src/test/kotlin/com/thoughts/app/ai/setup/ModelSetupCoordinatorTest.kt` — modify; new constructor dependency and the install-trigger assertion.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` — modify; expose the embedder, scheduler and `EmbeddingRepository` to instrumented tests.
- `app/src/main/kotlin/com/thoughts/app/domain/model/Note.kt` — modify; `IndexState.INDEXED` KDoc for the lexical-version rule.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/mapper/EmbeddingMapper.kt` — modify only if the 768 constant is single-sourced from `domain/embedding`; no schema change.
- `app/src/test/kotlin/com/thoughts/app/ai/embedding/EmbeddingInputFormatterTest.kt` — create.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/EmbedNoteUseCaseTest.kt` — create; fake embedder + fakes/real repos.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/EmbeddingPipelinePersistenceTest.kt` — create; real temporary ObjectBox store.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/EmbeddingWorkSchedulingTest.kt` — create; model-free enqueue/no-op/cancel.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/RealEmbeddingDeviceTest.kt` — create; opt-in `thoughtsRealEmbedding=1`.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/AiTestEntryPoint.kt` — modify; seed/clear helpers for chunked notes if needed.
- `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `CONTEXT.md` — update; see below.

## Visual Design Impact

- UI involved: no
- Design source: not applicable
- Screens or states affected: none. Readiness text already exists; only the underlying manifest values change.
- New design artifact required: no — the feature is background indexing. Run the existing screenshot suite to prove no reference drifted.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — add `ai/embedding`, `ai/work`, the `domain/embedding`/`domain/index` ports, the chunk-then-embed scheduler composition, and the WorkManager-without-Hilt-Worker decision.
- `CONSTRAINTS.md`: not needed — no new repo-wide MUST/MUST NOT beyond what already lives in `ARCHITECTURE.md` and this spec.
- `AGENTS.md`: not needed — startup path, stack and workflow are unchanged.
- `CONTEXT.md`: update — index-state glossary entry for `INDEXED` (chunks + embeddings current; lexical version gates lexical metadata).
- `docs/domain-model.md`: update — `INDEXED` writer/meaning, embedding limits, manifest marker semantics, interrupted `INDEXING` resumption.
- `docs/technical-discovery.md`: update — MediaPipe `TextFormatContext` usage, 512-token budget, WorkManager policy/retry split, default-suite model-free rule.
- `docs/risks-and-open-questions.md`: update — resolve “Product READY Still Needs the Embedding Pipeline”, replace the embedding half of the interrupted-index note, and record the residual risks below.

## Implementation Plan

1. Add the domain port/constants and the pure formatter with its unit tests; lock the 512-token budget behaviour first.
2. Implement `EmbedNoteUseCase` against fakes (formatting, ordering, failure, cancellation, supersession, manifest markers) and then against a real ObjectBox store (embeddings persisted, `INDEXED`, readiness `READY`).
3. Implement `MediaPipeTextEmbedder`, mirroring `LiteRtLmEngine` load checks; wire Hilt and prove the app builds without touching the schema.
4. Add the WorkManager scheduler/worker and compose `ReindexScheduler` as chunk-then-embed; add the bounded backlog trigger on pack install.
5. Add the model-free instrumented scheduling test and the opt-in real-model test; run the full verification matrix; update durable docs and harness state.
6. Stop and report if the pinned `.tflite` cannot be loaded by `TextEmbedder`; do not change pins, bundle a model, or switch runtimes without owner approval.

## Implementation Tasks

- [x] Add `domain/embedding/TextEmbedder.kt` and `domain/index/EmbeddingScheduler.kt`.
- [x] Implement `EmbeddingInputFormatter` with the 512-token budget, title cap, surrogate-safe word-boundary truncation and pass-through.
- [x] Write `EmbeddingInputFormatterTest` (document/query, over-budget, long title, blank title, emoji boundary, determinism).
- [x] Implement `EmbedNoteUseCase` (skip, CAS `INDEXING`, sequential document embeds, re-verify chunks, embeddings, markers, CAS `INDEXED`, `FAILED`, rethrow cancellation).
- [x] Write `EmbedNoteUseCaseTest` with a recording/throwing/suspending fake `TextEmbedder` (including a 767-float vector ⇒ `FAILED`).
- [x] Write `EmbeddingPipelinePersistenceTest` on a temporary ObjectBox store, asserting stored vectors, `INDEXED`, markers and `deriveAiReadiness(...).readiness == READY`.
- [x] Implement `MediaPipeTextEmbedder` with pin/size checks, single-thread confinement, `TextFormatContext` mapping and 768/finite validation.
- [x] Add `EmbeddingModule`, update `IndexingModule`, and extend `AiEntryPoint`.
- [x] Add `EmbeddingWorker`, `EmbeddingWorkNames` and `WorkManagerEmbeddingScheduler`; map outcomes to `success`/`retry`/`failure`/cancellation.
- [x] Compose `ReindexScheduler` as chunk-then-embed and enqueue the bounded backlog after the embedding pack installs.
- [x] Write `EmbeddingWorkSchedulingTest` (unique work, missing-pack failure without a model, cancel, no `INDEXED`).
- [x] Write the opt-in `RealEmbeddingDeviceTest` gated on `thoughtsRealEmbedding=1` plus the pinned file.
- [x] Run the verification matrix, update durable docs and harness state.

## Verification Plan

- `./init.sh` — expected `Baseline verification passed.`
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` — expected `BUILD SUCCESSFUL`, 0 failures/0 errors, only the pre-existing intentional skips (`RealModelPackDownloadTest`); assert the new suites are present and that no socket or model load occurs.
- `ANDROID_SERIAL=<device> bash scripts/gw.sh :app:connectedDebugAndroidTest` — expected 0 failures; includes `EmbeddingWorkSchedulingTest` and the existing suites, with `RealEmbeddingDeviceTest` self-skipping.
- Opt-in real model (only when the pinned file is already pushed to `/sdcard/Android/data/com.thoughts.app/files/models/`): `ANDROID_SERIAL=<device> bash scripts/gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.ai.RealEmbeddingDeviceTest -Pandroid.testInstrumentationRunnerArguments.thoughtsRealEmbedding=1` — expected 1 test / 0 failures and a logged 768-dimension result.
- `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` — expected all previews pass with `diffPercent 0.0` and no reference change.
- `bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath` — expected “No dependencies matching given input were found”.
- `git diff --exit-code -- app/objectbox-models/default.json` — expected exit 0 (no schema change).
- `git diff --check` — expected clean.
- Scope guards: `rg "import com\.thoughts\.app\.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature` (no matches), `rg "IndexState\.INDEXED" app/src/main/kotlin` (only `EmbedNoteUseCase` and models/tests), and `git status` showing no manifest, dependency, permission, backup or `init.sh` change.
- `./init.sh` stays the non-blocking baseline (`gradlew --version` + `assembleDebug`) and must not start long-running processes; device-backed checks are serialized per `AGENTS.md`. No new E2E harness exists or is warranted; unit + instrumented coverage is the repo's current gate.

## Evidence To Capture

- `./init.sh` output tail with the baseline line and exit code.
- Unit suite counts and the new suite names/test counts, with the raw `app/build/test-results/testDebugUnitTest/TEST-*.xml` path and timestamp.
- Connected suite counts, device/API/serial, and the raw `app/build/outputs/androidTest-results/connected/debug/...xml` path.
- Opt-in real-model log line (`embedder_load_ms`, `model_version`, `dimensions=768`, cosine similarity) plus the exact push command used, or an explicit “UNRUN” with the reason.
- Screenshot comparison counts with `diffPercent`, lint result if run, `dependencyInsight` output, schema guard exit code, `git diff --check` exit code.
- Source revision or working-tree fingerprint plus the list of changed files, so the validator can judge freshness.

## Validator Checklist

- [ ] Implementation stays within this feature's scope; no retrieval, lexical, UI, pin, dependency or schema work was added.
- [ ] Acceptance scenarios 1–9 pass, or an unrun scenario is explicitly declared with a reason.
- [ ] Default unit and instrumented suites never load or download a real model.
- [ ] `INDEXED` is written only through the body-guarded CAS and only after embeddings and markers are written.
- [ ] Cancellation leaves `INDEXING` and is rethrown; `FAILED` is written only while the body is current.
- [ ] `embeddingModelId`/`hnswIndexVersion` are written from the pinned manifest and `deriveAiReadiness` was not weakened.
- [ ] The `transport-backend-cct` exclusion, offline behavior and 768-dim COSINE HNSW contract are intact (`default.json` unchanged).
- [ ] Verification evidence is present, fresh and reproducible; `feature_list.json` and `PROGRESS.md` were updated correctly.
- [ ] Durable docs describe the as-built behaviour, including the `INDEXED`-with-lexical-version rule.

## Risks and Open Questions

- **Pinned artifact compatibility (highest risk).** The pinned artifact is a `.tflite`, while MediaPipe documentation shows `.task` for EmbeddingGemma. The opt-in device test is the gate that proves `TextEmbedder` can load these exact bytes with embedded task metadata. If it cannot, stop and report; changing the pin is a release action, and bundling or downloading another model is out of scope.
- **Estimated token budget.** MediaPipe does not expose the tokenizer, so the 512-token limit is enforced with a deliberately conservative character estimate. Over-long chunks lose their tail at a word boundary; the chunker's 15% overlap keeps that content discoverable from the neighbouring chunk.
- **Interrupted `INDEXING`.** A process kill mid-embed leaves `INDEXING`; the next scheduled or backlog run accepts that state. Notes that never get another trigger are only recovered by `index-rebuild-and-resilience`, which still owns the startup sweep.
- **WorkManager-level cancellation evidence.** The runner's cancellation contract is proven on the JVM; the instrumented test proves unique-work enqueue and `cancelUniqueWork`, but a worker that starts before the cancel can legitimately finish as `FAILED` when the pack is missing. The asserted invariant is “never `INDEXED`, no embeddings written”.
- **Residual orphan window.** A chunk replacement that does not change the note body (no current caller) between the re-verification and the embedding write could leave embeddings pointing at removed chunks. `ChunkRepository.replaceForNote` deletes a note's embeddings transactionally, so existing edit paths self-heal.
- **`READY` before a complete index.** Marker presence, not complete coverage, defines Ask usability; retrieval must tolerate `CHUNKED` notes once `hnsw-semantic-retrieval` lands.

## Repair Decision (2026-11-15, supersedes initial plan where stated)

Partial implementation is not accepted. Earlier default results (311 unit and 42 connected tests passing) did not cover real native initialization. The opted-in test fails before inference with `NoClassDefFoundError: CCTDestination`, reached through MediaPipe `TasksStatsProtoLogger`/`RemoteLoggingClient`, while `transport-backend-cct` is correctly excluded. This narrow supporting repair preserves model/dependency pins, backend exclusion, runtime choice and all acceptance gates.

### Relevant Skills Addendum

Continue the existing skills. No AGP upgrade skill applies: AGP stays 9.5.1. Use the public AGP instrumentation API documentation and the resolved 9.5.1 API as the build integration contract.

### Build-Time Logger Repair

Use `variant.instrumentation.transformClassesWith` and `InstrumentationScope.ALL` in all app variants, including debug and release. Put the visitor in small build-only `buildSrc` Java logic; compile against the existing AGP 9.5.1 API and a fixed ASM version matching its resolved classpath. Add no app/runtime dependency.

`isInstrumentable` must select exactly `com.google.mediapipe.tasks.core.logging.TasksStatsLoggerFactory`. Select exactly its public factory method `create(Landroid/content/Context;Ljava/lang/String;Ljava/lang/String;)Lcom/google/mediapipe/tasks/core/logging/TasksStatsLogger;`. Replace only its `INVOKESTATIC TasksStatsProtoLogger.create` call with the existing `TasksStatsDummyLogger.create`, changing that invocation's return descriptor from ProtoLogger to DummyLogger. Preserve the factory's public descriptor and all other instructions/classes. The dummy already implements `TasksStatsLogger`; no shadow class, runtime reflection, native/model edit or cache mutation is needed.

Fail the build if this selected factory lacks the expected method/call descriptor or exactly-one replacement count. Do not silently build after upstream ABI changes. Use public AGP method frame recomputation if needed. The inspected method is straight-line aload0/1/2, static factory call, areturn, so stack shape is unchanged.

Add a focused build-logic check transforming the REAL pinned AAR factory bytes, verifying one dummy call, no proto/remote call, preserved outer factory descriptor, and fail-closed mismatch behavior. Record transformed pre-dex bytecode and verify transform registration for both debug and release. Default fake tests alone cannot establish packaged behavior; the opted-in device test remains required.

### Required Scheduling Corrections

Before invoking `EmbedNoteUseCase` or changing state, worker preflight must validate installed EMBEDDING row, exact pin, file existence/path and size without loading the native embedder. Missing/mismatched packs return work failure while a `CHUNKED` note remains `CHUNKED`, enabling later install backlog discovery. A pack removed after preflight remains a guarded runner failure.

Replace the inline backlog embedding loop with a bounded discovery/dispatch pass: select active `CHUNKED`/`INDEXING` notes sorted by updatedAt then id, limit 50, enqueue per-note unique work under the same names as saves, with `KEEP` for backlog dispatch. Save-triggered new chunk sets retain `REPLACE`. Resolve/enqueue on a confined background dispatcher/executor, propagate cancellation, await enqueue operations before backlog success. Keep unique backlog `KEEP`. Do not cancel existing per-note retry chains.

Per-note requests retain three total transient attempts, including resumption from `FAILED`. A later successful note must never discard an earlier retry. Independent per-note dispatch removes aggregate-result overwrite and FAILED-note omission hazards. Add no startup recovery sweep, UI or broader reindex work.

Model-free tests must prove missing-pack preflight leaves `CHUNKED` with zero embed calls; one note's transient retry survives a different note's success; backlog respects an existing per-note retry request. Reuse current fakes and WorkManager instrumented facilities; defaults never load/download a model.

### Expected File and Documentation Changes

Permit `buildSrc/build.gradle.kts`, a small build-only ASM visitor/check, and `app/build.gradle.kts` transform registration as explicit supporting changes. The original no-dependency-work scope means no runtime dependency/pin changes; these build-only dependencies are allowed. Update ARCHITECTURE and technical discovery with the pinned factory descriptors, reason, integration and upgrade guard. Record residual upstream bytecode coupling in risks. AGENTS/init/manifest/schema/runtime pins/backend exclusion stay intact.

Revise scenario 7 to require preserving `CHUNKED` at worker preflight. Scenario 4 applies after preflight, including a race where the pack disappears between preflight and load. Existing technical approach worker/backlog paragraphs are superseded by this addendum. Replace the scope guard's blanket ban on build changes with the specific build-only exception above.

### Mandatory Verification and Evidence

Rerun default unit, connected and screenshot checks and the opted-in REAL model test after repairs. Earlier counts remain historical. Fingerprint buildSrc, Gradle registration, app and test sources; transformer changes invalidate previous APK evidence. Capture the build-logic guard result, transformed bytecode, exact local pinned model/revision/device, CCT-absent dependencyInsight, schema/diff guards, and raw reports. Device checks stay serialized.

Real inference must reach document AND query, each yielding 768 finite floats, repeated-input cosine approximately1, using the exact pinned bytes. New initialization/inference failures keep the feature in implementation; passing fakes is insufficient. The later physical bilingual/offline MVP acceptance remains mandatory.

Primary references: [AGP Instrumentation](https://developer.android.com/reference/tools/gradle-api/8.2/com/android/build/api/variant/Instrumentation), [ALL scope](https://developer.android.com/reference/tools/gradle-api/8.13/com/android/build/api/instrumentation/InstrumentationScope), [MediaPipe dummy logger](https://developers.google.com/edge/api/mediapipe/java/com/google/mediapipe/tasks/core/logging/TasksStatsDummyLogger). Local javap of tasks-core1.2.2 confirms sole factory static call and Dummy signature; local gradle-api9.5.1 confirms public transformClassesWith, scope and frame APIs. No claim of runtime success has been made.

### Repair Integration Amendment (2026-11-15)

The public AGP factory is implemented as a small abstract top-level class in `app/build.gradle.kts`, compiled against the project's existing AGP 9.5.1 plugin classpath. The ASM visitor and real-AAR guard stay in build-only Java `buildSrc`, with ASM 9.9 pinned and no AGP/Kotlin plugin dependency. This supersedes only the earlier buildSrc AGP dependency/factory-location detail: experiments exposed parent/child API identity splits, duplicate plugin loading, and Kotlin API shadowing when buildSrc carried the AGP API graph. The transformation target, method/invocation descriptors, all-variant ALL registration, exact-one fail-closed guard, backend exclusion, model/runtime pins and required verification remain unchanged.

### Runtime Packaging Repair Amendment (2026-11-15)

The logger repair exposed the next real failure: `SentencePiecePreprocessorCalculator` received an empty `ExternalFile` when opening the historical 179,132,472-byte raw `.tflite`. The official graph requires a task bundle containing a `.tflite` and `sentencepiece.model`; the raw artifact has no associated ZIP/tokenizer. Completing the authorized feature therefore includes this narrow packaging/pin correction, superseding the earlier prohibition on changing the embedding artifact pin only. Runtime dependencies, weights, LLM pin, backend exclusion, schema and all behavior/verification gates remain unchanged.

Use the official versioned URL `https://storage.googleapis.com/mediapipe-models/text_embedder/embedding_gemma/int4int8/1/embedding_gemma.task`, format `TASK`, filename `embedding_gemma.task`, version `embeddinggemma-300m-task-v1`, exact size 183,816,181 bytes and SHA-256 `913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad`. The downloaded `/1/` copy matches the discovery `latest` copy (HEAD generation `1782238254185462`, ETag `dabc0e55b47b898a38472d5d99f37892`). Inside it, `gemma.tflite` is exactly 179,132,472 bytes with the original pin SHA-256 `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a`; no model weights changed. The required `sentencepiece.model` is 4,683,319 bytes, SHA-256 `d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7`, and `manifest.pb` is 50 bytes. Gemma terms/acceptance remain unchanged. No release is published and no runtime model download is added.

Scenario9 and the real gate now provision that exact task bundle in app-private storage and must execute (not skip) document/query 768-finite-float and repeated-input cosine checks. The JVM pin contract must assert TASK/new exact source/hash/size, reject the old raw-installed row with `matchesInstalled`, and accept the current TASK row. A narrow downloader supporting fix makes the `AlreadyInstalled` fast path require full `matchesInstalled` metadata; a regression proves old metadata cannot prevent hash-verified adoption of the new filename. Existing raw rows remain readable but stale; a setup retry downloads/adopts the complete task, leaving old files untouched. The default download suite remains fake/offline, and no accepted historical feature record is rewritten.

Required supporting file changes additionally include `PinnedModelPacks.kt`, its focused pin tests, `ModelPackDownloader.kt` and one adoption regression, `RealEmbeddingDeviceTest` provisioning path, and the notice/architecture/technical/risk docs. The existing `ModelPackFormat.TASK` enum is reused, so no schema change is required. A later physical bilingual airplane-mode acceptance still remains mandatory.

Primary references: [official MediaPipe EmbeddingGemma model](https://developers.google.com/edge/mediapipe/solutions/text/text_embedder#models), [official graph bundle extraction](https://github.com/google-ai-edge/mediapipe/blob/master/mediapipe/tasks/cc/text/text_embedder/text_embedder_graph.cc). Runtime gate and local ZIP/hash inspection, not merely documentation, decide success.


## Implementer Completion Evidence (2026-11-15)

Status is `passing`, ready for independent validation; the validator checklist above intentionally remains pending. No commit/push/acceptance is claimed. Effective scope includes the two narrow repair amendments; the initial raw-TFLite assumption is historical and superseded by the byte-identical-weights official TASK packaging correction.

- Base `9d165e5`, startup baseline PASS (`/tmp/embedding-codex-baseline.log`). The final combined timeout600 gate with `ANDROID_SERIAL=emulator-5554` ran `:buildSrc:test :app:testDebugUnitTest :app:testDebugScreenshotTestDefaultTestSuite :app:lintDebug :app:connectedDebugAndroidTest :app:transformReleaseClassesWithAsm :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath` through `bash scripts/gw.sh`: PASS3m51s/144 tasks, raw `/tmp/embedding-codex-final-gate.log`.
- Fresh raw results: unit45 suites/318 tests/0 failures/0 errors/1 intentional download skip (`app/build/test-results/testDebugUnitTest/TEST-*.xml`); connected43 tests/0 failures/0 errors/2 real-opt-in skips on Thoughts_Test emulator-5554 Android17/API37 (`app/build/outputs/androidTest-results/connected/debug/TEST-Thoughts_Test(AVD) - 17.xml`); screenshot38/38 and every `PreviewScreenshot.diffPercent=0.0` (`app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results/TEST-*.xml`); build-logic3/3 real-AAR/fail-closed tests (`buildSrc/build/test-results/test/TEST-com.thoughts.buildlogic.MediaPipeLoggerVisitorTest.xml`); lint0 errors/4 warnings (`app/build/reports/lint-results-debug.xml`). Per-test default logcats contain zero native load/result tags even with the real task file present: only the UI readiness test seeds both rows without saving/enqueuing notes, scheduling tests clear rows/work/library, and real tests skip before loading.
- The packaging correction changes existing preview data: task version now ends `-task-v1`, and the displayed embedding size becomes184MB. Six AI setup references initially differed0.04-0.15%; visual inspection confirmed metadata-only differences, with layouts/controls unchanged. `:app:updateDebugScreenshotTestDefaultTestSuite` regenerated the expected references (`/tmp/embedding-codex-update-shots.log`), then the full comparison passed38/38. This supersedes only the original expectation of no reference updates; pixel equality remains the gate.
- Final REAL gate used the exact pinned official task pushed to `/sdcard/Android/data/com.thoughts.app/files/models/embedding_gemma.task` and `adb -s emulator-5554 shell am instrument -w -r -e class com.thoughts.app.ai.RealEmbeddingDeviceTest -e thoughtsRealEmbedding 1 com.thoughts.app.test/androidx.test.runner.AndroidJUnitRunner`. One executed test passed in2.937s; native load488ms; document/query each768 finite floats; repeated-input cosine1.00000; related pair0.59717; task183816181 bytes; versionembeddinggemma-300m-task-v1. Raw `/tmp/embedding-codex-real-final.log`, metrics `/tmp/embedding-codex-real-final-logcat.log`, final host metrics timestamp`2026-11-15 02:23:57.033+01:00`. Initial CCT and missing-tokenizer failures remain historical evidence and were not treated as passing.
- Executable/test/build fingerprint at passing gate+real run was322 files SHA256`5f07fb8f4d841402e159f98fd197c4972e1beb5f935964edad65f3c548a26ba0`. Only trailing blank lines were then removed, preserving every code body, test and reference pixel; exact per-file before/after hashes are in `/tmp/embedding-codex-cleanup.log`. Final fingerprint is`6ae1b75a259055ca78ef6a3a3caca8582d4ba6514972bda92df6e0be620121c9`. Algorithm: SHA256 of UTF8 LF-joined ordinal slash-normalized `relativePath:lowercaseFileSHA256`, no trailing LF. Scope: app/src, buildSrc/src, app/build.gradle.kts, buildSrc/build.gradle.kts, build.gradle.kts, settings.gradle.kts, gradle/libs.versions.toml, gradle.properties, gradle/wrapper/gradle-wrapper.properties, scripts/gw.sh, init.sh. EOF-only cleanup is explicitly mapped rather than misrepresented as an untested behavior change.
- `C:/Users/JP/AppData/Local/Temp/embedding-codex-evidence/snapshot.json` stores the counts, raw report paths/timestamps, fingerprint and source manifest location. The same directory stores javap reports of the transformed runtime artifacts: public factory descriptor preserved, exactly one Dummy call, no Proto/remote call. Source registers ALL instrumentation for every app variant; debug/release transformation tasks completed. CCT-absent dependencyInsight, schema diff and `git diff --check` pass; generated default.json backup was removed. Git Bash `/tmp` logs above are readable at `C:/Users/JP/AppData/Local/Temp/` on this host.

No runtime dependency, LLM pin, manifest, schema, UI flow or startup-harness change was introduced. The complete task pin and its visible preview metadata are the explicitly documented supporting correction. Later compatible physical bilingual airplane-mode MVP acceptance remains mandatory and unclaimed.


## Independent-Review Identity Repair Evidence (2026-11-15)

The initial implementation conflated the configured pin version with the stable vector family, and its configured-id unit test reinforced that error. The runner now always writes `Embedding.modelId = EMBEDDING_MODEL_ID` (`embeddinggemma-300m`). Its separate `embeddingModelVersion` parameter writes only `IndexManifest.embeddingModelId`; the production provider passes pin.version (`embeddinggemma-300m-task-v1`). This restores the existing contract; no model/schema migration or scope extension is introduced.

- [x] Replace the conflation assertion with distinct family/version regression checks.
- [x] Exercise the production provider on real temporary ObjectBox, reopen it, find rows by family, reject version-key lookups, and verify the pinned-version manifest.
- [x] Exercise the same provider with real Android repositories/current pins and a fake embedder, proving the wiring without loading a model.
- [x] Fresh gate: `ANDROID_SERIAL=emulator-5554 timeout 600 bash scripts/gw.sh :app:testDebugUnitTest :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.ai.EmbeddingWorkSchedulingTest`; PASS1m20s/96 tasks, `/tmp/embedding-codex-identity-gate.log`. Unit45 suites/319 tests/0 failures/0 errors/1 intentional skip; focused device6/0 failures/0 errors/0 skips, timestamp`2026-11-15T13:11:01`. ObjectBox persistence4 cases pass; device logs have zero native load tags.

Current322-file fingerprint is `7062af9e53ac3adb19b4b9ac2af3221c0cca6b4bd4574e89570f648ff4d8b2c3`, using the preceding canonical scope/algorithm. `C:/Users/JP/AppData/Local/Temp/embedding-codex-identity-evidence/` contains snapshot.json, source-fingerprint.txt, changed-source-files.json and preserved fresh unit/device reports. Compared with prior`6ae1b75a259055ca78ef6a3a3caca8582d4ba6514972bda92df6e0be620121c9`, exactly five files changed: EmbedNoteUseCase.kt, EmbeddingModule.kt, EmbedNoteUseCaseTest.kt, EmbeddingPipelinePersistenceTest.kt and EmbeddingWorkSchedulingTest.kt. Other317 scoped files are byte-identical. Prior full connected43 raw reports are preserved at `embedding-codex-evidence/prior-connected`; current connected output is the focused6-test run.

Evidence reuse is limited to unchanged components: native adapter and its real test/pin bytes (one real PASS, 768 finite document/query floats and cosine1), buildSrc/Gradle logger instrumentation (three real-AAR checks, debug/release transformation), screenshots/references (38/38), and prior lint/backend checks. Fresh319-unit/6-device results cover the changed runner/provider/storage behavior. Schema diff and whitespace guards pass; generated backup was removed. Current status is `passing`, ready for independent validation; the validator checklist is intentionally not marked accepted. Earlier all-green tests did not establish the now-corrected identity behavior. No commit/push, independent acceptance or final physical bilingual offline MVP acceptance is claimed.
