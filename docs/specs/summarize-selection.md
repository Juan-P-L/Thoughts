# Feature Implementation Spec: Summarize selected notes

## Source Feature

- `id`: `summarize-selection`
- `area`: `ai-actions`
- `depends_on`: `ai-readiness-states` (`accepted`), `note-chunking-and-index-state` (`accepted`), `transform-note-selection` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`
- Base: `main` @ `e932aeae`
- Worktree / branch: `my_thoughts-worktrees/summarize-selection` / `feature/summarize-selection`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/litert-lm/SKILL.md` - required. Follow the critical mandates: model outside the APK from an absolute path, `Engine.initialize()` never on the main thread, one single-thread executor owns the engine and conversation, streaming through `sendMessageAsync`, `cancelProcess` before `close`, and close each resource exactly once. If a 0.19.1 symbol differs from the skill, read the LiteRT-LM Android guide/README before changing code; do not guess.
- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 4* (fake LLM seam instead of mocking the runtime), *Step 5* (JVM tests for the generator, session ViewModel and persistence), *Step 8* (screen-level previews for streaming/completed/saved/error states) and *Step 9* (state restoration for the editable preview). Device coverage uses the existing instrumented + screenshot suites; no new test dependency is added.
- `.agents/skills/navigation-3/SKILL.md` - required. The result screen is a ViewModel-scoped `TransformPrompt` entry; read the typed-arguments, saveable-back-stack and ViewModel-store recipes before wiring the entry and back behavior. No new back stack is introduced.
- `.agents/skills/jetpack-compose-performance/SKILL.md` - required. Collect the prompt `StateFlow` once at the route, keep streamed text in one immutable state and coalesce token updates (about 50 ms) so the whole screen is not recomposed for every token. Keep the preview editor stable and avoid per-row flows.
- `.agents/skills/edge-to-edge/SKILL.md` - required for the bottom action dock. The root `Scaffold` keeps sole ownership of the navigation-bar inset; the result screen uses `contentWindowInsets = WindowInsets(0.dp)` and must not add `navigationBarsPadding()`.

Workflow skills:

- `.agents/skills/feature-implementer/SKILL.md` - implementation and self-verification.
- `.agents/skills/feature-validator/SKILL.md` - independent validation and evidence review.

Evaluated and not selected:

- `adaptive`: phone-first slice; no rail, two-pane or list-detail layout.
- `android-permissions-security`: no permission, network, storage or credential change. Inference stays offline.
- `android-profiler`, `anr-audit-and-fix`: timing is recorded by the device test and a log line; no profiling harness is added.
- `r8-analyzer`, `android-cli`, `media3-cast-integration`, `ml-kit-genai-prompt-api`: not relevant; the LLM is LiteRT-LM, not ML Kit, and no release/minification or emulator reconfiguration is involved.
- `litert-runtime`: only a `.litertlm` text model is used, not a `.tflite` compiled model.

## Goal

Turn the Transform prompt summary into the first real Transform AI action. When the user hands off a selection with the default `summarize` preset, the app loads the installed Gemma language pack through LiteRT-LM, builds a grounded summary prompt from the selected note snapshot, streams the result into an editable Markdown preview, and lets the user save it as a Generated Note or discard it. Saving persists provenance (AI Job, AI Result, AI Sources) and creates a normal Note with `origin = AI`.

This is one vertical slice through the existing Transform selection → prompt route → preview. It does not add Ask AI, retrieval, embeddings, model download, or the other Transform presets.

## Non-Goals

- No Ask AI, retrieval, embeddings, HNSW, lexical scoring, index writes, or generated-note provenance UI.
- No `key_insights`, `action_items`, `timeline` or `generate_note` prompt behaviour. Those presets stay visible in the picker; the result screen shows a localized "not available yet" state and starts no AI work. `transform-presets` owns them.
- No user-instruction field, suggested-title generation, title editing or Ask follow-up. The save title is a fixed localized plural.
- No cloud AI, telemetry, analytics, network call, new permission, or model-pack download. The model file comes from the existing installed pack.
- No schema change, new entity/column/index, or change to `app/objectbox-models/default.json`.
- No change to note/tag CRUD, autosave, soft delete/undo, backup, Settings, AI setup/download, readiness derivation or the AI gate.
- No new dependency; `litertlm-android` and `mediapipe-tasks-text` are already declared. No GPU/native-library manifest change: this slice uses the CPU backend.
- No WorkManager, foreground service, notification or background generation.
- No `init.sh` behaviour change; it stays the non-blocking startup gate.

## Job Story

When I have selected several notes and chosen Summarize,
I want to see the on-device model write a summary I can edit, then save or discard,
so I get a reusable Generated Note without sending my notes anywhere.

## Users And Permissions

- Single local app user: can summarize their own active notes, edit the preview and save/discard. No accounts, roles, sharing or gated resources.
- All note and model data stays on-device. The only network operation remains the existing one-time model download; this feature makes no request.
- Developer/agent: can run JVM tests, the assigned device's instrumented suite, the screenshot suite, lint and `./init.sh`; the real Gemma device test is opt-in because it needs the 584 MB model on the device.

## Acceptance Scenarios

### Scenario 1: Summarize and stream

Given the language pack is `INSTALLED`, readiness for Transform is ready, and notes A and B are selected with `summarize`
When the prompt opens
Then it shows the source count, the `Summary` title, an "on-device" footer, a "Preparing notes…" status, then a growing Markdown preview as tokens arrive; Save is disabled while streaming and Stop is available.
When the stream completes
Then the status disappears, the preview becomes editable, and Save as note / Discard are enabled.

### Scenario 2: Edit and save

Given a completed preview
When I edit the Markdown and tap `Save as note`
Then one new active Note is created with `origin = AI`, the edited body, the localized summary title and `aiResultId` set; the AI Result is marked saved, every source note has an AI Source row with its title snapshot and excerpt, the note is scheduled for indexing, and the screen shows `Saved as a note` with `Open note` and `Done`.

### Scenario 3: Stop generation

Given a stream is in progress
When I tap `Stop` or leave the screen
Then generation is cancelled, no partial AI Result is kept, the preview clears, the AI Job becomes `CANCELLED`, and the screen offers `Try again` and `Discard`; the library is unchanged.

### Scenario 4: Discard

Given a completed, edited preview
When I tap `Discard` or press back
Then the prompt pops to Transform, no Note/AI Result/AI Source is created, the library is unchanged, and the selection/preset remain on the Transform screen.

### Scenario 5: Missing or empty sources

Given the prompt route carries ids that are now deleted or have blank bodies
When the prompt loads
Then missing ids are dropped; if at least one non-blank note remains it is summarized; if none remains the screen shows `The selected notes are no longer available.` or `These notes have no text to summarize.`, starts no job, and offers Back. No out-of-range or stale id is sent to the model.

### Scenario 6: Engine unavailable or failure

Given the LLM file is missing, the installed row is stale, or `Engine.initialize()`/generation throws
When generation starts
Then the screen shows a localized engine/generation error with `Try again` and `Open AI setup`, no AI Result or Note is created, and the AI Job becomes `FAILED`; the app remains usable in Notes-Only Mode.

### Scenario 7: Long selection (map-reduce)

Given the selected notes exceed the prompt budget
When generation runs
Then the app summarizes groups of notes first and streams only the final synthesis; the status shows `Summarizing part 1 of N`, then `Writing summary…`; cancellation at any stage stops all later stages; the saved note keeps provenance for every source note.

### Scenario 8: Non-Summarize preset

Given the route carries `key_insights`, `action_items`, `timeline` or `generate_note`
When the prompt opens
Then it shows the source count and preset plus a localized "This preset isn't available yet. Use Summarize." state, starts no AI job and creates no result. An unknown preset id falls back to `summarize`.

### Scenario 9: Recreation and interrupted jobs

Given a completed or saved preview
When the activity is recreated
Then the prompt route, job and preview/saved state survive because the `TransformPrompt` entry owns the ViewModel.
Given the process died during generation
When a later prompt session starts
Then any previous `QUEUED`/`RETRIEVING`/`GENERATING`/`STREAMING` AI Job is marked `FAILED` before the new job is created; no interrupted result is resumed.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json` - one-feature workflow, accepted dependencies, required verification and current AI state.
- `CONTEXT.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `DESIGN.md`, `ARCHITECTURE.md` - AI Job/Result/Source/Generated Note semantics, prompt budget, map-reduce, CPU/executor rules, Transform-result UI and package boundaries.
- `docs/specs/ai-readiness-states.md`, `docs/specs/note-chunking-and-index-state.md`, `docs/specs/transform-note-selection.md` - accepted readiness, chunk stage, selection/handoff and verification patterns.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt`, `NavigationKeys.kt` - `TransformPrompt(sourceNoteIds, presetId)` typed route, per-entry ViewModel scoping and back dispatch.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/{TransformPromptScreen,TransformRoute}.kt`, `feature/transform/{TransformSelectionViewModel,TransformPreset,TransformSelectionUiState}.kt` - current summary-only prompt and handoff.
- `app/src/main/kotlin/com/thoughts/app/domain/model/{Note,AiJob,AiResult,AiSource,ModelPack,PinnedModelPack}.kt`, `domain/repository/{NoteRepository,AiRepository}.kt` - origin, index state, AI models, pin matching and repository surface.
- `app/src/main/kotlin/com/thoughts/app/data/repository/{NoteRepositoryImpl,AiRepositoryImpl}.kt`, `data/objectbox/{entity,mapper}` - revision-counter invalidation, transactional writes and AI row mapping.
- `app/src/main/kotlin/com/thoughts/app/ai/setup/InstalledPackEngineWarmup.kt`, `ai/download/{ModelPackFileStore,FileModelPackFileStore,ModelPackDownloader}.kt`, `ai/di/{AiSetupModule,ModelDownloadModule}.kt` - installed-pack validation, model file naming and Hilt wiring.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/{AiSetupViewModel,AiEntryPoint}.kt`, `ui/ai/AiSetupGate.kt` - readiness/gate contract, entry-point pattern and engine-failure copy.
- `app/src/main/kotlin/com/thoughts/app/domain/index/ReindexScheduler.kt` - scheduling a saved note for chunking.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorViewModel.kt` - `STALE`/`NOT_INDEXED` and schedule-after-save convention.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - existing Transform/plural/error strings.
- `app/src/test/kotlin/com/thoughts/app/feature/{notes,ai}/*`, `app/src/androidTest/kotlin/com/thoughts/app/{transform,navigation,ai}/*`, `app/src/screenshotTest/kotlin/com/thoughts/app/ui/TransformSelectionScreenshotTest.kt` - fakes, test tags, device seeding, Hilt entry points and preview patterns.

### Existing Patterns To Follow

- Single `:app` module; `ui` → `feature` → `domain` <- `data` / `ai`. `feature` and `ui` never import `ai` or `data`; a domain port hides the engine.
- `TransformPrompt` is a nested Navigation 3 entry with a ViewModel scoped by `rememberViewModelStoreNavEntryDecorator()`; screens are stateless and a `*Route` collects the `StateFlow` once.
- Note/AI writes go through repositories under `@IoDispatcher`; multi-row writes use `store.callInTx`; note observation uses the revision-counter flow and `NoteRepository.notifyExternalWrite()`.
- Installed model files live under `models/<fileName>` in app-private storage and are validated against the compiled pin; an `INSTALLED` row is not sufficient if the file is missing/stale.
- All copy lives in `values/` and `values-es/`; no hard-coded UI strings.
- Tests: JUnit 4 + `kotlinx-coroutines-test`, real temporary ObjectBox stores for persistence, Compose instrumented tests with repository seeding, and Compose Preview Screenshot Testing.

### Current Gaps

- No LLM is loaded or called anywhere; `ai/` contains download/setup/indexing only.
- `TransformPromptScreen` renders only a count and preset; it has no ViewModel, generation, preview, save or discard.
- `ModelPackFileStore` exposes sizes/hashes but not the installed file's absolute path.
- `AiRepository` has no interrupted-job cleanup, and there is no atomic way to write an AI Result, its sources and the Generated Note together.
- Existing navigation tests open the prompt with `Summarize` while only a fake installed row exists; once generation is real they must avoid starting inference (see Verification Plan).

## Technical Approach

### 1. Engine port and LiteRT-LM adapter

Create a pure domain port in `domain/inference/LanguageModelEngine.kt`:

```kotlin
data class LanguageModelRequest(
  val systemInstruction: String,
  val prompt: String,
  val maxOutputTokens: Int,
  val temperature: Double = 0.2,
)

interface LlmEngine {
  /** Streams text deltas. Cancelling the collector cancels the request. */
  fun generate(request: LanguageModelRequest): Flow<String>
}
```

`ai/inference/LiteRtLmEngine` implements it behind a singleton, owns `Executors.newSingleThreadExecutor()` and its `asCoroutineDispatcher()`, and keeps one lazily loaded `Engine` for the app process. `ensureLoaded()` must run on that executor under a `Mutex`, resolve the first `LLM` pack row, require `PinnedModelPack.matchesInstalled`, get the absolute path from `ModelPackFileStore.finalPath(fileName)`, verify the file exists and its size matches, then `Engine(EngineConfig(modelPath = ..., backend = Backend.CPU(), cacheDir = context.cacheDir.path)).initialize()`. Store the engine only after `initialize` returns; never close an engine whose init failed. Cache the loaded engine for the session.

Each generation creates a fresh `Conversation` (no cross-request history) with the request system instruction and `SamplerConfig(topK = 10, topP = 0.95, temperature = 0.2)`, collects `sendMessageAsync(prompt)`, and emits each chunk's text. All engine, conversation, cancellation and close work runs on the same executor. On collector cancellation or error, call `cancelProcess()` and then `close()` exactly once in `NonCancellable` cleanup; keep the engine loaded for the next request. If the 0.19.1 API does not expose an output-token cap, stop collecting/append at the approximate cap instead. Log only `model_load_ms` and model version, never note text.

Add `fun finalPath(fileName: String): String` to `ModelPackFileStore`; `FileModelPackFileStore` returns `File(modelsDir, validated(fileName)).absolutePath`. No schema, dependency or manifest change. CPU only; do not add GPU native-library entries in this slice.

### 2. Prompting, budget and map-reduce

Create `ai/prompting/SummaryPrompt.kt` as pure Kotlin with `SUMMARY_PROMPT_TEMPLATE_VERSION = "summary-v1"`, a system instruction ("You summarize user notes. Use only the supplied notes. Do not invent facts. Reply in <language>. Return Markdown with no preamble.") and deterministic user prompts that include numbered note titles and bodies.

Use conservative character-based estimation (`ceil(chars / 4)`, plus a small per-note overhead). Constants: 2,048-token context, 512-token output reserve, 200-token prompt reserve, 1,100-token map input, 160-token map output. If one prompt fits, do a single streaming pass. Otherwise pack whole notes (and, for one oversized note, paragraph/sentence segments) into map groups, summarize each group non-streamed, then recursively group partial summaries (bounded to three levels) and stream only the final synthesis. Never drop source notes silently; every retained note contributes provenance.

`ai/summarization/LlmSummaryGenerator` implements `domain/ai/SelectionSummary.kt`:

```kotlin
data class SummarySource(val noteId: Long, val title: String, val bodyMarkdown: String)
data class SummaryRequest(val sources: List<SummarySource>, val language: String)

sealed interface SummaryEvent {
  data class Stage(val phase: SummaryPhase, val completed: Int = 0, val total: Int = 0) : SummaryEvent
  data class Delta(val text: String) : SummaryEvent
  data class Completed(val markdown: String, val firstTokenMillis: Long, val elapsedMillis: Long) : SummaryEvent
  data class Failed(val reason: SummaryFailure) : SummaryEvent
}
enum class SummaryPhase { PREPARING, SUMMARIZING_PART, WRITING_FINAL }
enum class SummaryFailure { NO_CONTENT, MODEL_UNAVAILABLE, GENERATION_FAILED }

interface SelectionSummaryGenerator {
  fun generate(request: SummaryRequest): Flow<SummaryEvent>
}
```

Blank bodies are filtered; no non-blank body -> `Failed(NO_CONTENT)`. Map failures abort with `Failed(GENERATION_FAILED)` and no result. `firstTokenMillis` is measured from `generate()` start to the first delta of the final stream (so it includes load time for a single pass). Record `first_token_ms`, `elapsed_ms`, `source_count` and `map_steps` through `android.util.Log` in the `ai` layer only.

### 3. Prompt session and persistence

Replace the placeholder with `feature/transform/TransformPromptViewModel`, created in `entry<TransformPrompt>` with a `Factory` matching the Navigation 3 recipe. Inputs: `sourceNoteIds`, `presetId`, localized `generatedTitle`, `language`, `NoteRepository`, `AiRepository`, `GeneratedNoteRepository`, `SelectionSummaryGenerator`, pinned LLM version, `clock`.

On init:

1. If the preset resolves to anything other than `SUMMARIZE`, publish `UNSUPPORTED_PRESET` and stop. Unknown/blank id falls back to `SUMMARIZE`.
2. Load each source id with `NoteRepository.get`; keep only active, non-blank notes. Empty -> `EMPTY_SOURCES`.
3. `AiRepository.failIncompleteJobs(now, "interrupted")` (states `QUEUED`, `RETRIEVING`, `GENERATING`, `STREAMING` -> `FAILED`).
4. Create `AiJob(action = SUMMARIZE, scope = SELECTION, sourceNoteIds = kept ids, presetId = "summarize", llmModelVersion, promptTemplateVersion = "summary-v1", createdAt = now, state = GENERATING)`.
5. Collect `generator.generate(SummaryRequest(snapshot, language))` in `viewModelScope`. Update the job to `STREAMING` on the first delta, `COMPLETED` on completion, `CANCELLED` on stop, `FAILED` with a non-content error on failure.

The preview is in-memory until save. Coalesce deltas into one `StateFlow` update about every 50 ms and flush on completion. `Stop` cancels the collection, calls the job update, clears the draft and publishes `CANCELLED`. Back/`onCleared` does the same for an in-flight stream. Job updates are best-effort and never contain note text.

`save()` calls `GeneratedNoteRepository.save(GeneratedNoteDraft(jobId, generatedTitle, draft, source snapshots, now))`. `discard()` cancels if needed and pops; it writes no Note/Result/Source. `draft` edits are allowed only in the completed state; save uses the edited text.

Add a narrow `AiRepository.failIncompleteJobs(atMillis: Long, error: String): Int` query-and-update. Add `domain/ai/GeneratedNoteRepository.kt`:

```kotlin
data class AiSourceDraft(val noteId: Long, val noteTitle: String, val excerpt: String)
data class GeneratedNoteDraft(
  val jobId: Long, val title: String, val bodyMarkdown: String,
  val sources: List<AiSourceDraft>, val createdAt: Long,
)
interface GeneratedNoteRepository { suspend fun save(draft: GeneratedNoteDraft): Note }
```

`data/repository/GeneratedNoteRepositoryImpl` performs one `store.callInTx`: create `AiResult` (`completedAt = createdAt`), create one `AiSource` per draft (rank = order, `chunkId = null`, title snapshot, ~200-character whitespace-collapsed excerpt), create `Note(origin = AI, aiResultId = result.id, indexState = STALE, createdAt = updatedAt = now)`, then update the result's `savedNoteId`. After commit, call `noteRepository.notifyExternalWrite()` and `reindexScheduler.schedule(note.id)`. Bind it in `RepositoryModule`; expose it plus `AiRepository` and `SelectionSummaryGenerator` through `AiEntryPoint`.

### 4. UI, navigation and accessibility

`ui/transform/TransformPromptScreen.kt` becomes a stateless result screen (a new `TransformPromptRoute.kt` collects the ViewModel):

- `Scaffold` with `contentWindowInsets = WindowInsets(0.dp)` and a top app bar titled `summary_title`; back cancels an in-flight stream and pops.
- Context card: localized source count (reuse `transform_selected_count`), preset label and `Processed on device` footer with the existing shield/`ic_transform` icon.
- Status row: `Preparing notes…`, `Summarizing part %1$d of %2$d`, or `Writing summary…`, with a polite progress indicator; do not announce every token.
- Preview: an `OutlinedTextField` (or themed `BasicTextField`) labelled `Summary`, filling the remaining height with its own scroll. Read-only while streaming; editable when completed/saved; `draftMarkdown` is the only source of truth. Empty while preparing.
- Bottom dock: streaming -> full-width `Stop`; completed -> primary `Save as note` plus secondary `Discard`; cancelled/failed -> `Try again` plus `Discard` (engine error also shows `Open AI setup`); saved -> `Open note` plus `Done`; unsupported/empty -> `Back`. Disable Save for blank text. Generated note saves use the AI `tertiary`/`onTertiary` pair; no second navigation-bar inset.
- Stable test tags: `transform_prompt_screen`, `summary_context`, `summary_status`, `summary_preview`, `summary_stop`, `summary_save`, `summary_discard`, `summary_retry`, `summary_open_setup`, `summary_open_note`, `summary_done`, `summary_error`, `summary_saved`.
- Accessibility: 48 dp targets, labelled field, merged status semantics, completion/error announced politely, no streaming token spam, 320 dp / 1.3x / 2x font scale without clipping.

In `Navigation.kt`, build the prompt ViewModel from `repositories.notes`, the new AI entry-point members, the route arguments, `Locale.getDefault().language`, and the localized plural title from `resources.getQuantityString(R.plurals.generated_summary_title, count, count)`. `onOpenNote` pushes `NoteEditor(noteId)` on the Transform stack; `onBack`/`Done` call `navigator.goBack()`. Existing `TransformPrompt` route key stays unchanged.

### 5. Strings and test seams

EN/ES additions (update `transform_prompt_title` to `Summary` / `Resumen`, remove unused `transform_prompt_body`): `summary_status_preparing`, `summary_status_part`, `summary_status_writing`, `summary_preview_label`, `summary_stop`, `summary_stopped`, `summary_save`, `summary_discard`, `summary_saved`, `summary_open_note`, `summary_done`, `summary_retry`, `summary_error_engine`, `summary_error_generation`, `summary_error_empty`, `summary_error_missing`, `summary_unsupported_preset`, `summary_on_device`; plural `generated_summary_title` (EN one/other, ES one/many/other).

Add test fakes: `FakeLanguageModelEngine` (configurable deltas/failure/never-ending flow), `FakeSelectionSummaryGenerator`, `FakeAiRepository` and `FakeGeneratedNoteRepository`. Keep the real ObjectBox persistence test as the provenance proof.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/inference/LanguageModelEngine.kt` - create; engine request port.
- `app/src/main/kotlin/com/thoughts/app/domain/ai/SelectionSummary.kt` - create; summary request/events/failure/generator port and prompt-version constant.
- `app/src/main/kotlin/com/thoughts/app/domain/ai/GeneratedNoteRepository.kt` - create; atomic save draft and port.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/AiRepository.kt` - modify; `failIncompleteJobs`.
- `app/src/main/kotlin/com/thoughts/app/ai/download/ModelPackFileStore.kt` - modify; `finalPath`.
- `app/src/main/kotlin/com/thoughts/app/ai/download/FileModelPackFileStore.kt` - modify; absolute final path.
- `app/src/main/kotlin/com/thoughts/app/ai/inference/LiteRtLmEngine.kt` - create; CPU LiteRT-LM adapter, lazy load, streaming, cancellation, cleanup.
- `app/src/main/kotlin/com/thoughts/app/ai/prompting/SummaryPrompt.kt` - create; versioned templates and token budget.
- `app/src/main/kotlin/com/thoughts/app/ai/summarization/LlmSummaryGenerator.kt` - create; single-pass/map-reduce generator.
- `app/src/main/kotlin/com/thoughts/app/ai/di/InferenceModule.kt` - create; bind `LlmEngine` and `SelectionSummaryGenerator` as singletons.
- `app/src/main/kotlin/com/thoughts/app/data/repository/AiRepositoryImpl.kt` - modify; interrupted-job cleanup.
- `app/src/main/kotlin/com/thoughts/app/data/repository/GeneratedNoteRepositoryImpl.kt` - create; transactional result+sources+note save.
- `app/src/main/kotlin/com/thoughts/app/data/di/RepositoryModule.kt` - modify; bind `GeneratedNoteRepository`.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` - modify; expose `AiRepository`, `GeneratedNoteRepository`, `SelectionSummaryGenerator`.
- `app/src/main/kotlin/com/thoughts/app/feature/transform/TransformPromptUiState.kt` - create; phases, draft, errors and derived flags.
- `app/src/main/kotlin/com/thoughts/app/feature/transform/TransformPromptViewModel.kt` - create; load notes, job lifecycle, streaming, stop, save, discard, factory.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformPromptScreen.kt` - modify; stateless streamed/editable result screen.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformPromptRoute.kt` - create; collect state, back handling, editor push.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - modify; prompt ViewModel/factory, title/language, callbacks.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - modify; new copy and plural, remove placeholder body.
- `app/src/test/kotlin/com/thoughts/app/ai/**` - create; prompt, generator, engine-cleanup (fake) and file-path tests.
- `app/src/test/kotlin/com/thoughts/app/feature/transform/**` - create; prompt ViewModel streaming/stop/save/discard/unsupported/missing-source tests and fakes.
- `app/src/test/kotlin/com/thoughts/app/data/**` - create; `GeneratedNotePersistenceTest` (real ObjectBox transaction/provenance) and interrupted-job test.
- `app/src/androidTest/kotlin/com/thoughts/app/transform/RealSummaryDeviceTest.kt` - create; opt-in real Gemma generation + latency log.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - modify; use `Key insights` so navigation tests never start inference.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/TransformSelectionScreenshotTest.kt` - modify; replace the prompt preview with streaming/completed/saved/error/unsupported/dark/320 dp states.
- `app/src/screenshotTestDefaultDebug/reference/` - generated; commit changed/new references.
- `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md` - update; engine/prompt/save boundaries and as-built behavior.
- `PROGRESS.md`, `feature_list.json` - implementer/validator; status and evidence.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, `app/objectbox-models/default.json`, `AndroidManifest.xml`, backup rules, `init.sh` - expected **no change**.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` - Transform Prompt and Result, AI Action Button, AI Badge/footer, Layout, Accessibility Baseline; the Stitch Transform synthesis concept is inspiration only.
- Screens/states affected: preparing, streaming, completed/editable, edited, saving, saved, stopped, engine error, generation error, empty/missing sources, unsupported preset, dark, 320 dp/1.3x.
- Tokens: primary Save uses `tertiary`/`onTertiary`; context/preview surfaces use `surfaceContainer`; errors use `error`; the on-device footer uses `surfaceContainerHigh`/`tertiary`. Never use Material baseline lavender/pink roles.
- Accessibility: 48 dp targets, labelled preview field, polite completion/error announcements (not every token), no color-only state, single navigation-bar inset, no clipping at 320 dp/1.3x.
- New design artifact required: no; the component and states already exist.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - record `domain/inference`, `ai/inference`, `ai/prompting`/`ai/summarization`, the lazy CPU engine, streaming/cancellation, job lifecycle, transactional generated-note save, and that `feature`/`ui` remain engine-free.
- `docs/domain-model.md`: update - summary flow, in-memory preview vs persisted AI Result, Generated Note/provenance creation, interrupted-job `FAILED` rule, summarize-only preset boundary.
- `docs/technical-discovery.md`: update - LiteRT-LM 0.19.1 CPU integration, single-thread executor, 2k budget/map-reduce, first-token logging, real-device test command.
- `docs/risks-and-open-questions.md`: update - measured latency/quality, CPU-only decision, map-reduce quality, interrupted-job cleanup, summarize-only preset.
- `CONTEXT.md`, `DESIGN.md`, `AGENTS.md`, `CONSTRAINTS.md`: not needed - terminology, visual direction and workflow rules do not change.

## Risks And Mitigations

- **Reference-device latency/quality is unproven.** The device test records first-token and total time; it does not gate on a target. CPU-only keeps the manifest simple; GPU stays a later decision.
- **First generation includes multi-second model load.** Show "Preparing notes…" immediately, load lazily once per process, and log `model_load_ms`; keep the engine cached across prompts.
- **Map-reduce can lose detail or produce uneven summaries.** Bound the levels, keep note titles, and make map failures fatal rather than silently skipping notes.
- **A 2k budget with a heuristic estimator can truncate.** Reserve output/prompt space, use whole-note groups, and make the budget constants explicit and tested.
- **An `INSTALLED` row can point at a missing/stale file.** Verify existence and size before `Engine.initialize`; map failure to a visible engine error and keep the app in Notes-Only Mode.
- **Generation/save is a long user action.** It is cancellable, single-flight per screen, never backgrounded, and a process death is treated as an interrupted `FAILED` job on the next session.
- **Existing instrumented tests open the prompt with Summarize.** Update `AppNavigationTest` to choose `Key insights`; `TransformSelectionTest` already does. Do not seed fake installed rows and expect a real model load.
- **No cross-screen job lock.** Only one prompt exists at a time and the session is scoped to its entry; a second concurrent prompt is not possible in the current shell.

## Implementation Plan

1. Load the required skills; run `./init.sh` and record the green baseline.
2. Add `ModelPackFileStore.finalPath`, the pure prompt builder and generator port tests.
3. Implement `LiteRtLmEngine` and `LlmSummaryGenerator`; test single-pass, map-reduce, failure and cancellation with the fake engine.
4. Add `failIncompleteJobs`, `GeneratedNoteRepository` and its real-ObjectBox provenance test; bind in Hilt.
5. Add `TransformPromptUiState`, `TransformPromptViewModel` and JVM session tests (stream, stop, save, discard, missing sources, unsupported preset).
6. Build the stateless result screen/route, wire `Navigation.kt` and `AiEntryPoint`, and add EN/ES strings.
7. Update navigation/screenshot tests, then add the opt-in real-Gemma device test.
8. Run unit, connected, screenshot, lint and scope guards; update durable docs and record evidence.

## Implementation Tasks

- [x] Run `./init.sh` and record the baseline.
- [x] Add `finalPath`, prompt templates, budget and `domain/ai` ports with JVM tests.
- [x] Implement the LiteRT-LM engine adapter and map-reduce summary generator with fake-engine tests.
- [x] Add interrupted-job cleanup and the transactional generated-note repository with real-ObjectBox tests.
- [x] Add the prompt ViewModel and fake-LLM tests for streaming, cancellation, save and discard.
- [x] Implement the streamed editable preview, save/discard dock and saved/error/unsupported states.
- [x] Wire the typed prompt route, ViewModel factory, title/language, editor push and EN/ES strings.
- [x] Update navigation and screenshot tests; add the opt-in real-Gemma device test.
- [ ] Run unit, connected, opt-in device, screenshot, lint and scope checks; capture evidence. Unit,
  screenshot, lint and scope checks ran, and `:app:assembleDebugAndroidTest` compiled the instrumented
  sources. Connected and the opt-in real-Gemma device test could not run because no device or emulator
  was attached (`adb devices` was empty).
- [x] Update `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and `feature_list.json`.

## Implementation Notes

- Build deviation: LiteRT-LM `0.19.1` ships Java 21 bytecode. `app/build.gradle.kts` now sets
  `sourceCompatibility`/`targetCompatibility = JavaVersion.VERSION_21` and `kotlin { jvmToolchain(21) }`
  (with a comment). Without it, kapt/ObjectBox stub generation failed against the Java 17 toolchain.
  No dependency, manifest, permission, backup or `init.sh` change was made.
- The completion preview stays editable only in `COMPLETED`; `SAVED` renders the saved Markdown read-only
  and shows the saved banner. Save is disabled for blank text and during the save request.
- Delta coalescing uses a one-shot debounce (`delay(50)` per window), not a permanently scheduled tick,
  so `advanceUntilIdle`/paused streams stay quiet. The `Completed` event cancels the pending flush and
  writes the final Markdown synchronously.
- Back and Stop both cancel the stream and mark the job `CANCELLED`; the route's `BackHandler` calls the
  ViewModel then pops. `onCleared` performs a best-effort `CANCELLED` write on a separate cleanup scope.
  There is deliberately no `ON_STOP` cancellation, so activity recreation keeps the prompt entry.
- No engine load happens in the ordinary device suite: `AppNavigationTest` prompt cases and the
  selection prompt case choose `Key insights`, which shows the unsupported-preset state without a job.
- `TransformPromptUiState` uses `savedNoteId` (not a generic saved part) so `Open note` can push the
  created note.
- Locale: navigation reads `LocalConfiguration.current.locales[0].language` instead of
  `Locale.getDefault()`; lint rejects the non-observable locale read.
- The screenshot update task does not delete stale references; the old `TransformPromptPreview`
  reference was removed manually. The comparison now covers 7 summary references.
- The opt-in `RealSummaryDeviceTest` assumes-skip before any engine work unless
  `thoughtsRealModel=1` and the pinned LLM file exists. It was not run in this worktree, but
  `:app:assembleDebugAndroidTest` compiled and packaged the instrumented APK so the new test and the
  edited `AppNavigationTest` are verified to build.
- ObjectBox rewrote `app/objectbox-models/default.json` line endings during builds and produced a
  `.bak`; both were restored/removed. The content (and therefore the schema) is unchanged.

## Verification Plan

Use Git Bash for every Gradle command. Redirect output to a log and inspect the tail; never pipe `gradlew` through PowerShell. Apply a 600 s timeout (1800 s for the real-model run). Do not start, wipe or reconfigure an emulator; use the assigned device via `ANDROID_SERIAL`.

- **Baseline:** `./init.sh` exits `0` and prints `Baseline verification passed.`; it still starts no long-running process.
- **JVM:** `bash scripts/gw.sh :app:testDebugUnitTest --rerun` exits `0`. Required new suites:
  - `SummaryPromptTest` - single-pass vs map-reduce budget, titles/bodies, language, no-content.
  - `LlmSummaryGeneratorTest` - streamed deltas, final `Completed` metrics, map-reduce order, fake-engine failure, cancellation (no later stage runs).
  - `TransformPromptViewModelTest` - streaming preview, 50 ms coalescing, stop clears partial and marks `CANCELLED`, save uses edited Markdown and creates an AI Note/provenance, discard creates nothing, missing/blank sources, unsupported preset, interrupted-job cleanup call.
  - `GeneratedNotePersistenceTest` (real ObjectBox) - one transaction creates the AI Result, rank-ordered sources with title snapshots, an active `origin = AI` Note with `aiResultId`, result `savedNoteId`, and schedules reindex.
  - `AiRepositoryInterruptedJobsTest` - only non-terminal jobs become `FAILED`.
- **Connected (normal, model-free):** `ANDROID_SERIAL=<assigned> bash scripts/gw.sh :app:connectedDebugAndroidTest` exits `0`. Existing suites stay green; `AppNavigationTest` and `TransformSelectionTest` must not start inference (use `Key insights` in the prompt cases). `RealSummaryDeviceTest` is skipped unless opted in.
- **Real Gemma device test (required verification item):** place the pinned LLM file on the device and run opt-in. Example:
  ```bash
  adb push <local>/gemma3-1b-it-int4.litertlm \
    /sdcard/Android/data/com.thoughts.app/files/models/gemma3-1b-it-int4.litertlm
  export ANDROID_SERIAL=<assigned-serial>
  bash scripts/gw.sh :app:connectedDebugAndroidTest \
    -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.transform.RealSummaryDeviceTest \
    -Pandroid.testInstrumentationRunnerArguments.thoughtsRealModel=1 \
    > /tmp/thoughts-summary-real.log 2>&1; code=$?; tail -n 240 /tmp/thoughts-summary-real.log; exit $code
  ```
  The test seeds two short notes, seeds the exact pinned LLM row, runs the real generator, asserts a non-blank Markdown result and prints/logs `first_token_ms`, `elapsed_ms`, `source_count` and the model version. Without the argument or the file it must `Assume`-skip before loading the engine. Record the output and the device/emulator identity in `feature_list.json`/`PROGRESS.md`; emulator timing is not a reference-device benchmark.
- **Screenshots:** `bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite` then `:app:testDebugScreenshotTestDefaultTestSuite` passes; commit the prompt streaming/completed/saved/error/unsupported/dark/320 dp references.
- **Lint:** `bash scripts/gw.sh :app:lintDebug` exits `0` with no new error.
- **Scope guards:**
  ```bash
  git diff --exit-code -- app/objectbox-models/default.json
  git diff --check
  git grep -n "com.google.ai.edge.litertlm" -- app/src/main/kotlin
  git grep -n "com.thoughts.app.ai\|com.thoughts.app.data" -- app/src/main/kotlin/com/thoughts/app/feature
  ```
  Expected: no schema change; one engine adapter plus its DI module and the device-test source only; no `feature` import of `ai`/`data`; no new dependency/permission/network/backup/`init.sh` change.
- No persistent E2E framework exists (no UI Automator/Appium); JVM fake tests, the normal connected suite, the opt-in real-model test and screenshots are the flow-level coverage. `./init.sh` stays the non-blocking gate.

## Evidence To Capture

- `./init.sh` exit status and `Baseline verification passed.`
- JVM result lines and the new suite names/counts, including the explicit fake-LLM streaming/stop/save/discard cases.
- Connected XML counts for the normal suite and the `RealSummaryDeviceTest` skip/run state.
- Real-Gemma output: device/emulator, model version, `first_token_ms`, `elapsed_ms`, source count and non-blank result.
- Screenshot comparison result and committed reference paths.
- Lint result (0 errors; list any new warning).
- `git diff --exit-code -- app/objectbox-models/default.json` and `git diff --check` results; scope-guard output.
- Confirmation that no note content appears in logs, no network call is made by inference, and no new dependency/permission/backup/`init.sh` change exists.
- `feature_list.json` evidence and the `PROGRESS.md` session log, including any deviation from this spec.

## Validator Checklist

- [ ] Implementer and validator loaded `litert-lm`, `testing-setup`, `navigation-3`, `jetpack-compose-performance` and `edge-to-edge`.
- [ ] Scope stays inside Summarize: no Ask AI, retrieval, embeddings, index writes, other presets, user instruction, suggested title or provenance UI.
- [ ] The engine loads only from an installed, pin-matching LLM file, off the main thread, on a single-thread executor; conversations are closed once and cancellation calls `cancelProcess` first.
- [ ] Streaming updates the preview without per-token whole-screen recomposition; completion makes it editable; Save uses the edited Markdown.
- [ ] Stop/back cancels and discards the partial result; Discard leaves the library unchanged; neither creates an AI Result or Note.
- [ ] Saving creates exactly one active `origin = AI` Note with `aiResultId`, one saved AI Result, rank-ordered AI Sources with title snapshots/excerpts, and schedules the note for indexing.
- [ ] Missing/blank sources and non-Summarize presets are handled without starting AI or crashing.
- [ ] Long selections use map-reduce; cancellation at any stage stops later stages; first-token/total time is logged without note content.
- [ ] EN/ES strings exist for every state; the preview field is labelled; controls are ≥48 dp; status is announced politely; 320 dp/1.3x has no clipping.
- [ ] The fake-LLM tests cover streaming, cancellation, save and discard; the real-Gemma device test produces a summary and records first-token latency.
- [ ] No schema, dependency, permission, network, backup or `init.sh` change; `feature`/`ui` do not import `ai`/`data`.
- [ ] Durable docs and the required evidence are updated; `feature_list.json` is not advanced without the verification items above.
