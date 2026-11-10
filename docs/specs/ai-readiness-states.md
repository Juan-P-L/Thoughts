# Feature Implementation Spec: Expose AI readiness and model warm-up

## Source Feature

- `id`: `ai-readiness-states`
- `area`: `ai-setup`
- `title`: Expose AI readiness and model warm-up
- `depends_on`: `model-pack-download` (satisfied: `accepted`, including the real-artifact extension)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`
- Worktree: `my_thoughts-worktrees/ai-readiness-states`. The planner created no branch, commit, or
  status change; implementation and evidence updates belong to the implementer/validator.

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 1* (inventory the existing JUnit 4,
  Compose UI test, and Compose Preview Screenshot setup), *Step 4* (fakes for the new ports), *Step 5*
  (JVM tests for the pure readiness derivation, the coordinator, the warm-up, and the ViewModel),
  *Step 8* (screenshot states for notes-only/degraded/ready/warming), *Step 9* (Compose behavior tests
  for the setup screen and the gates), *Step 10* (navigation from Settings and back) and *Step 11*
  (320 dp / 1.3x). Deviation: this repo keeps ObjectBox tests as JVM tests and does not use Hilt test
  modules; instrumented tests use `EntryPointAccessors` on the real application graph, so no new Hilt
  test infrastructure is added.
- `.agents/skills/navigation-3/SKILL.md` - required. Read
  `references/android/guide/navigation/navigation-3/recipes/passingarguments.md` for the typed
  `NavKey` and basic `ViewModelProvider.Factory` pattern and `common-ui.md` for per-entry ViewModel
  scoping. A new nested `AiSetup` destination is pushed on the back stack of whichever top-level
  destination opened it; no new back stack is created.
- `.agents/skills/edge-to-edge/SKILL.md` - required. Keep the shell's single-inset rule: the root
  `Scaffold` owns the navigation-bar inset, the new setup screen owns its `Scaffold`/top app bar
  (`contentWindowInsets = WindowInsets(0.dp)`), and nothing adds a second bottom inset. The scrollable
  setup content must stay usable at 320 dp / 1.3x and with the shell bottom bar visible.
- `.agents/skills/jetpack-compose-performance/SKILL.md` - required. Apply *Category 1* (keep new UI
  state immutable and derived, no unstable annotation hacks), *Category 3* (stable keys/`contentType`
  for the model and capability rows) and *Category 5* (collect each ViewModel `StateFlow` once in the
  route; no per-row flow collection and no per-row `stringResource` recomposition loops).

Workflow skills:

- `.agents/skills/feature-implementer/SKILL.md` - implementation and self-verification.
- `.agents/skills/feature-validator/SKILL.md` - independent validation and evidence review.

Evaluated and not selected:

- `adaptive`: phone-first MVP; no rail, two-pane, or list-detail layout is added. The setup content
  is a single scrolling column.
- `android-permissions-security`: no permission, IPC, or credential change. The existing one-time
  download is the only network path; the terms link opens the user's browser.
- `litert-lm`, `litert-runtime`, `ml-kit-genai-prompt-api`: no model load, prompt, or inference. The
  warm-up is an engine handshake seam, not a LiteRT-LM/MediaPipe initialization.
- `anr-audit-and-fix`, `r8-analyzer`: no heavy work on the main thread and no release/minification
  change.
- `android-cli`: reference only for `adb` inspection. Do not start, wipe, or reconfigure an emulator.

## Intent

Make AI readiness a real, capability-aware product state and give the app one setup surface for it.
The user sees whether AI is off (Notes-Only Mode), partly ready, or ready; which capability each
state covers; both model packs with size, license, download progress, verification, failure, and
retry; and an explicit Gemma Terms acceptance plus notice/link before the first download. AI
surfaces (Transform and Ask AI) are disabled with a setup call to action while their capability is
not ready, and the first model-engine handshake is visible before the first AI action.

This is a state-machine plus UI/glue slice over the accepted download engine. It adds no inference,
no embeddings, no indexing, no background worker, and no model load.

## Scope

- A pure `deriveAiReadiness(packs, indexManifest)` derivation with product-level
  `NOTES_ONLY` / `DEGRADED` / `READY` plus per-capability readiness for `TRANSFORM` and `ASK`.
- A transient, injectable engine warm-up contract (`COLD -> WARMING -> WARM | FAILED`) with a
  capability-aware handshake that validates the installed pack row against the compiled pin.
- One dedicated setup/readiness surface (`AiSetup` nested route) reachable from Settings and from
  every disabled AI action, showing readiness, both packs, progress/verification/retry, storage
  guidance, the Gemma notice/link, and license acceptance.
- License acceptance persisted in a DataStore preferences file and enforced before the first
  download, not only by button state.
- An application-scoped download coordinator so a 728 MB download survives leaving the setup screen
  (but not process death) and duplicate "Download" taps cannot start a second session.
- Reactive readiness: `ModelPackRepository.observeAll()` and `IndexManifestRepository.observe()`,
  both revision-counter flows with no schema change.
- Gates: Transform's AI action and Ask AI's surface are disabled with a short reason and "Set up AI"
  when the capability is blocked, and show the warming state before the first AI action.
- EN/ES strings, test tags, screenshot references, JVM tests, instrumented tests, lint.

## Non-Goals

- No LiteRT-LM or MediaPipe initialization, model load, tokenizer, prompt, streaming, AI Job,
  Transform/Summarize execution, embeddings, retrieval, or index build.
- No Ask AI conversation UI, question input, or retrieval gating logic. Ask stays a placeholder with
  a readiness gate.
- No WorkManager, foreground service, notification, or download progress while the app is gone. The
  coordinator is in-process and application-scoped; a process kill cancels it and the engine's
  partial file resumes later.
- No model update check, version negotiation, custom model import, re-verify/repair action, or model
  deletion/"free space" action.
- No ObjectBox entity, column, index, or `app/objectbox-models/default.json` change. Readiness is
  derived; only the DataStore preference is added.
- No new dependency, permission, manifest, backup, or `init.sh` change. The terms link opens the
  platform browser; the app makes no network call of its own outside the engine.
- No onboarding screen, Home readiness card, prompt-template work, or navigation rewrite beyond the
  single nested `AiSetup` route.
- No change to notes, tags, search, editor, backup, or indexing behavior.

## Job Story

When I open Transform or Ask AI,
I want to see whether AI can actually run on this device and be told exactly what is missing,
so I can either start the one-time setup with confidence about size, license, and storage, or keep
using my notes without dead buttons or silent failures.

## Users And Permissions

- Single local app user: can read readiness, open setup, accept the Gemma Terms, start/cancel the
  one-time download, and continue in Notes-Only Mode. No account, role, or gated resource exists.
- No runtime permission is added. `INTERNET` (install-time, already present) is used only by the
  download engine; the readiness feature itself performs no network call.
- The license-acceptance record is a local DataStore preference; it is not sensitive, not backed up
  (Auto Backup is disabled), and is cleared by uninstall or "clear data".
- Developer/agent: can run JVM tests, Compose instrumented tests on the assigned device, the
  screenshot suite, lint, and `./init.sh`. Instrumented tests must never start a real download.

## Definitions And Domain

| Term | Meaning |
| --- | --- |
| AI Readiness | Product-level state derived from model-pack rows and the index: `NOTES_ONLY`, `DEGRADED`, `READY`. `READY` requires every capability to be ready. |
| Capability | `TRANSFORM` (selected-note work, needs the LLM pack) or `ASK` (library Q&A, needs LLM + embedding packs and a usable index). |
| Capability readiness | Per-capability `isReady` plus the ordered set of blockers (`LANGUAGE_PACK`, `EMBEDDING_PACK`, `INDEX`). |
| Usable pack | A `ModelPack` row whose `state == INSTALLED`. Absent, `CORRUPT`, or `FAILED` rows are not usable. |
| Engine warm-up | Transient, process-scoped handshake before the first AI action: `COLD`, `WARMING`, `WARM`, `FAILED(reason)`. Not persisted. |
| Warm-up failure | `NOT_INSTALLED` (required row missing/not installed) or `STALE_PACK` (row does not match the compiled pin). |
| Setup session | One coordinated download of the missing packs, LLM first then EMBEDDING, serialized by the engine. |
| License acceptance | Local acknowledgement of the Gemma Terms of Use recorded before the first download; required, revocable only by clearing app data. |
| Notice sentence | The verbatim Gemma sentence from `model-packs/NOTICE.txt`: `Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms`. |
| Index usable | `IndexManifest` exists with a non-blank `embeddingModelId` and `hnswIndexVersion > 0`. No writer produces this in this slice; `embedding-pipeline` must. |
| Model pack row status | UI view of one pack: `NOT_DOWNLOADED`, `WAITING`, `DOWNLOADING`, `VERIFYING`, `INSTALLED`, `FAILED`, `NEEDS_REDOWNLOAD`. |

Readiness rules (single source of truth, implemented as a pure function):

| Condition | Product | Transform | Ask |
| --- | --- | --- | --- |
| No pack row is `INSTALLED` | `NOTES_ONLY` | blocked by `LANGUAGE_PACK` | blocked by `LANGUAGE_PACK`, `EMBEDDING_PACK`, `INDEX` |
| LLM installed only | `DEGRADED` | ready | blocked by `EMBEDDING_PACK`, `INDEX` |
| Both installed, index not usable | `DEGRADED` | ready | blocked by `INDEX` |
| Both installed, index usable | `READY` | ready | ready |

New domain API (names may be adjusted only if the final names are recorded in the spec's as-built
notes):

```kotlin
// domain/setup/AiReadiness.kt
enum class AiReadiness { NOTES_ONLY, DEGRADED, READY }
enum class AiCapability { TRANSFORM, ASK }
enum class AiReadinessBlocker { LANGUAGE_PACK, EMBEDDING_PACK, INDEX }

data class CapabilityReadiness(
  val capability: AiCapability,
  val isReady: Boolean,
  val blockers: Set<AiReadinessBlocker>, // insertion order is the display order
)

data class AiReadinessSnapshot(
  val readiness: AiReadiness,
  val transform: CapabilityReadiness,
  val ask: CapabilityReadiness,
  val llmPack: ModelPack?,
  val embeddingPack: ModelPack?,
  val indexUsable: Boolean,
)

fun deriveAiReadiness(packs: List<ModelPack>, indexManifest: IndexManifest?): AiReadinessSnapshot
```

```kotlin
// domain/setup/AiEngineWarmup.kt
sealed interface EngineWarmupPhase {
  data object Cold : EngineWarmupPhase
  data object Warming : EngineWarmupPhase
  data object Warm : EngineWarmupPhase
  data class Failed(val reason: EngineWarmupFailure) : EngineWarmupPhase
}
enum class EngineWarmupFailure { NOT_INSTALLED, STALE_PACK }

interface AiEngineWarmup {
  fun observe(capability: AiCapability): StateFlow<EngineWarmupPhase>
  /** Idempotent, non-suspending, single-flight per capability; safe to call from composition. */
  fun prepare(capability: AiCapability)
}
```

```kotlin
// domain/setup/ModelSetup.kt
interface ModelSetup {
  /** Latest engine status; `Idle` before any session and after a process restart. */
  val status: StateFlow<ModelPackDownloadStatus>
  val sessionActive: StateFlow<Boolean>
  /** Starts the missing-pack session (LLM first, then EMBEDDING). No-op while a session is active. */
  fun downloadAll()
  fun cancel()
}
```

```kotlin
// domain/setup/LicenseAcceptanceStore.kt
interface LicenseAcceptanceStore {
  val isAccepted: Flow<Boolean>
  suspend fun accept(acceptedAtMillis: Long)
  /** Test/QA support: clears the local acceptance record. */
  suspend fun clear()
}
```

## Acceptance Scenarios

### Scenario 1: Notes-only first run

Given the device has no model-pack rows and no index manifest
When I open Transform, Ask AI, or Settings
Then readiness is `NOTES_ONLY`; Transform shows a gate ("Transform needs the language model") with a
`Set up AI` action and a disabled `Transform (n)` action; Ask AI shows a gate with the same call to
action; Settings shows the notes-only state and an `Open AI setup` button.

### Scenario 2: License acceptance is required before the first download

Given I opened AI setup with no acceptance recorded
When the setup screen renders
Then the Gemma notice sentence, a `Gemma Terms of Use` link, the acceptance checkbox, and "Download
models" are visible; the download button is disabled and the hint says acceptance is required.

When I check the box and tap `Download models`
Then the acceptance is persisted (`acceptedAt`), the models are offered as not-downloaded until the
engine reacts, and a second tap while the session is active starts no second session.

When I return to the setup screen later without clearing app data
Then acceptance is still recorded, no checkbox is required again, and the download button is enabled
if a pack is missing.

### Scenario 3: Download progress, verification, cancellation, and retry

Given acceptance is recorded and both packs are missing
When the session starts
Then the language-model row shows increasing bytes and percentage from
`Downloading(role, bytesDownloaded, totalBytes)`, the other row shows `Waiting`, `Cancel download`
is available, and Cancel returns the row to `Not downloaded` (the engine persists `ABSENT` and keeps
the `.part`) with a `Try again` path that resumes from the partial.

When the language pack verifies
Then the row shows `Checking the download…` (no percentage), then `Installed`, and the embedding
download starts automatically in the same session.

Given the session ended `Failed` or `Corrupt`
Then the screen shows a localized error (network/HTTP, checksum, size, or storage) with `Try again`,
which calls `downloadAll()` again and resumes from the partial, plus `Not now` to keep Notes-Only
Mode.

Given the engine emitted `BlockedInsufficientStorage(required, available)`
Then the screen shows both formatted sizes, starts no download, and notes stay usable.

### Scenario 4: Capability-aware readiness

Given both packs are `INSTALLED` and the index is not usable
When I open Transform, Ask AI, and Settings
Then the product state is `DEGRADED` ("AI is partly ready"), Transform is ready and its gate is gone,
Ask AI shows "Needs indexed notes", and Settings lists both capabilities with their state.

Given the index manifest later reports a non-blank embedding model id and a positive HNSW version
When readiness is recomputed
Then both capabilities are ready and the product state is `READY`.

### Scenario 5: Warming is visible before the first AI action

Given Transform is ready and the process-wide warm-up is `COLD`
When I open Transform
Then the gate shows `Starting the on-device engine…` and `Transform (n)` is disabled; the handshake
runs once and reaches `WARM` for a row that matches the compiled pin, after which the gate disappears
and the action is enabled.

Given the installed row does not match the compiled pin (stale version, file name, size, or SHA-256)
Then the warm-up ends `FAILED(STALE_PACK)` and the gate shows an engine error with a repair path into
AI setup; the AI action stays disabled.

### Scenario 6: Pack corruption and repair path

Given the LLM row is `CORRUPT` and the embedding row is `INSTALLED`
Then the product state is `DEGRADED`, Transform is blocked with "needs a re-download", Ask AI is
blocked by the language pack and the index, and `Try again` starts a fresh download that the engine
restarts from zero after deleting the corrupt partial.

### Scenario 7: Notes remain usable in every state

Given any readiness, download, or warm-up state
When I create, edit, tag, search, export, or import notes
Then every notes feature behaves exactly as before, and no AI surface performs work it cannot
support.

### Scenario 8: Settings entry and back

Given I am on Notes
When I open Settings and tap `Open AI setup`
Then the setup route is pushed on the Notes back stack, shows readiness and both packs, and back
returns to Settings, not to another tab. The same route pushed from the Transform or Ask AI gate
pops back to that destination.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `ARCHITECTURE.md`, `DESIGN.md`,
  `docs/build-brief.md`, `docs/domain-model.md`, `docs/technical-discovery.md`,
  `docs/risks-and-open-questions.md`, `docs/specs/model-pack-download.md`,
  `docs/specs/transform-note-selection.md`, `docs/validations/model-pack-download.md`.
- `domain/model/ModelPack.kt`, `PinnedModelPack.kt`, `ModelPackDownloadStatus.kt`,
  `IndexManifest.kt`; `domain/repository/ModelPackRepository.kt`, `IndexManifestRepository.kt`,
  `NoteRepository.kt`.
- `data/repository/ModelPackRepositoryImpl.kt`, `IndexManifestRepositoryImpl.kt`,
  `data/objectbox/entity/ModelPackEntity.kt`, `data/objectbox/mapper/ModelPackMapper.kt`,
  `data/di/RepositoryModule.kt`.
- `ai/download/ModelPackDownloader.kt`, `ModelPackFileStore.kt`, `PinnedModelPacks.kt`,
  `ai/di/ModelDownloadModule.kt`, `ai/di/IndexingModule.kt` (`@ApplicationScope`),
  `ai/indexing/IndexNoteUseCase.kt` (manifest writer).
- `Navigation.kt`, `NavigationKeys.kt`, `ui/shell/AppBottomBar.kt`, `ui/settings/SettingsScreen.kt`,
  `ui/settings/BackupSettingsRoute.kt`, `ui/transform/TransformScreen.kt`,
  `ui/transform/TransformRoute.kt`, `ui/askai/AskAiScreen.kt`, `ui/theme/Color.kt`.
- `feature/notes/NotesEntryPoint.kt`, `feature/transform/TransformSelectionViewModel.kt` (factory
  pattern), `feature/notes/NotesViewModel.kt` (flow-combination and fake patterns).
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml`, `model-packs/NOTICE.txt`,
  `app/build.gradle.kts` (`androidx.datastore.preferences` is already declared),
  `gradle/libs.versions.toml`.
- Tests: `app/src/test/.../ai/download/{FakeModelPackRepository,FakeModelPackHttpClient,
  ModelPackDownloaderTest}.kt`, `data/ObjectBoxTestBase.kt`, `feature/notes/MainDispatcherRule.kt`,
  `app/src/androidTest/.../{navigation/AppNavigationTest,notes/NotesTestEntryPoint,
  transform/TransformSelectionTest}.kt`,
  `app/src/screenshotTest/.../{AppShellScreenshotTest,TransformSelectionScreenshotTest}.kt`.
- `app/objectbox-models/default.json` - the baseline that must remain byte-identical.

### Existing Patterns To Follow

- `ui -> feature -> domain <- data / ai`. Domain types stay pure Kotlin; `feature` must not import
  `ai` or `data` types. The downloader is an `ai` type, so the feature depends on the new
  `domain/setup` ports, not on `ModelPackDownloader`.
- A `@Singleton` `@ApplicationScope CoroutineScope` already exists (`ai/di/IndexingModule`) and is
  the pattern for long-lived, in-process work such as the download session and the warm-up handshake.
- Observation uses per-repository revision counters (`TagRepository.observeAll`,
  `NoteRepository.observeActive`), not ObjectBox reactive queries.
- ViewModels are created with the Navigation 3 basic factory and read dependencies from a Hilt
  `@EntryPoint` resolved once in `Navigation.kt`.
- Screens are stateless with `*Route` wrappers; all user-visible copy lives in `values/` and
  `values-es/`, selection/state is never color-only, and screens use explicit DESIGN tokens.
- JVM tests use JUnit 4, `MainDispatcherRule`, `runTest`, real temporary ObjectBox stores, and fakes
  for platform seams; instrumented tests seed the real graph through `NotesTestEntryPoint` and clean
  up in `@Before`/`@After`.
- Gradle calls go through `bash scripts/gw.sh` with a 600 s timeout and redirected logs.

### Current Gaps

- No AI Readiness type, derivation, state machine, or capability split exists. `CONTEXT.md` and
  `docs/domain-model.md` still describe a global rule ("both packs installed and the index is
  usable") that contradicts the accepted capability-aware plan recorded in `PROGRESS.md` Session 022.
- `ModelPackRepository` and `IndexManifestRepository` have no observation API, so read-only
  readiness cannot react to installs.
- No ViewModel, entry point, route, screen, gate, test tag, or string exists for AI setup; the
  Settings AI-readiness and Models sections are static `ListItem`s and `AskAiScreen` is a static
  placeholder with no state.
- `TransformScreen`'s action is ungated and `AppNavigationTest` assumes it always opens the prompt.
- No DataStore instance exists in `data/`; the dependency is declared but unused.
- The Gemma notice lives only in `model-packs/NOTICE.txt` at the repository root and is not packaged,
  so the app needs the verbatim sentence as a non-translatable string.
- No model engine exists, so warm-up cannot load model bytes in this slice; the state contract and
  the injectable seam must be established now.
- The planner did not run Gradle; baseline evidence is Session 031. The implementer must rerun
  `./init.sh` and the verification chain below.

## Design

### Ownership and reactive flow

One pure derivation owns readiness; each surface owns its own `AiSetupViewModel` instance created in
its `NavEntry`. There is no global UI singleton.

```
ModelPackRepository.observeAll() ─┐
IndexManifestRepository.observe() ─┼─> deriveAiReadiness() ─> AiReadinessSnapshot
LicenseAcceptanceStore.isAccepted ─┤
ModelSetup.status / sessionActive ─┤
AiEngineWarmup.observe(capability) ┘        └─> AiSetupUiState (feature/ai)
```

`AiSetupViewModel` combines those flows with `combine` (nested combines if needed, then
`distinctUntilChanged()`), exposes a single `StateFlow<AiSetupUiState>`, and exposes commands:
`acceptLicense()`, `downloadAll()` (returns without effect unless accepted and not busy),
`cancelDownload()`, `prepare(capability)`, `retryDownload()` (alias of `downloadAll`).
The Transform route also keeps its existing `TransformSelectionViewModel`; readiness is a **separate**
parameter so selection state stays untouched.

### Readiness, blockers, and degraded UX

- `deriveAiReadiness(packs, indexManifest)` is pure and total: null rows, unknown roles, and
  duplicate rows are tolerated (first row per role wins, matching the one-row-per-role repository).
- Stock text is capability-based, not a raw enum: Notes only -> "AI is off", Degraded -> "AI is partly
  ready", Ready -> "AI is ready". Each capability row shows Ready or the ordered blockers.
- Transform is never blocked by the embedding pack or the index. Ask is blocked by any missing
  pack and by an unusable index. The product state is `READY` only when both capabilities are ready,
  so `READY` is reachable only after `embedding-pipeline` writes the index markers. This is the
  accepted capability-aware reading of `CONTEXT.md`; the durable docs must be corrected accordingly.

### Warm-up contract (decision: real state machine, handshake work, no model load)

- `AiEngineWarmup` is a process-scoped `@Singleton`; `observe(capability)` returns a stable
  `StateFlow`; `prepare(capability)` is non-suspending, idempotent, and single-flight per capability.
- Production `InstalledPackEngineWarmup(manifest, modelPacks, @ApplicationScope scope)`:
  1. set `Warming` synchronously before dispatching;
  2. on the application scope, read the required pack rows for the capability (`LLM` for Transform;
     `LLM` + `EMBEDDING` for Ask);
  3. fail `NOT_INSTALLED` unless each required row is present and `INSTALLED`;
  4. fail `STALE_PACK` unless each row matches its compiled `PinnedModelPack` (role, runtime, format,
     version, fileName, sizeBytes, sha256, sourceUrl, license) via a new pure helper
     `PinnedModelPack.matchesInstalled(pack)`;
  5. otherwise set `Warm`.
- No model bytes are read or loaded here. This is deliberate: the slice must not add an engine, and
  the handshake still performs a real correctness check so a stale or mismatched row can never be
  handed to a future loader. `summarize-selection`/`litert-lm` integration must replace this binding
  with the real loader behind the *same* port and keep the `Warming -> Warm/Failed` contract, which
  is what makes a multi-second first load visible before the first action.
- Trigger: the route calls `prepare(capability)` when the capability is ready (idempotent, so
  recomposition is safe). The gate and the AI action are disabled while `Warming`, show an error with
  a retry while `Failed`, and are enabled only at `Warm`.

### Download session (decision: application-scoped coordinator, not the ViewModel)

- `ai/setup/ModelSetupCoordinator(@Inject downloader: ModelPackDownloader, @ApplicationScope scope)`
  implements `ModelSetup`.
- `downloadAll()` ignores the call while a session is active, launches one application-scoped
  coroutine, and downloads `LLM` first, then `EMBEDDING` only when the LLM reached `Installed` or
  `AlreadyInstalled`. `sessionActive` is `true` from launch until the session finishes; `status`
  forwards `downloader.status`.
- `cancel()` cancels that job; the engine keeps the partial and persists `ABSENT`/`FAILED` per its
  accepted contract.
- Leaving the setup screen does not cancel the download because the scope is application-wide; a
  process kill still does. No WorkManager, notification, or foreground service is added.
- License enforcement lives in `AiSetupViewModel.downloadAll()` (returns unless
  `licenseAccepted == true`) and in the button's enabled state. The coordinator assumes the caller
  already gated it.

### License acceptance (decision: DataStore, in scope)

- `data/preferences/DataStoreLicenseAcceptanceStore` stores `gemma_terms_accepted_at` (Long, epoch
  ms) in a `PreferenceDataStore` named `ai_setup`; `isAccepted` maps the key to a boolean flow.
- Provided by a new `data/di/PreferencesModule` with
  `PreferenceDataStoreFactory.create(scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
  produceFile = { context.preferencesDataStoreFile("ai_setup") })`. No new dependency
  (`androidx.datastore:datastore-preferences` is already declared).
- Acceptance is recorded when the user activates `Download models` with the checkbox checked; checking
  the box alone does not persist. If already accepted, the screen shows an "accepted" row instead of
  the checkbox, with the same notice and link.
- The notice sentence is an exact, non-translatable string
  (`translatable="false"` in `values/`, mirrored verbatim in `values-es/`). The link opens
  `https://gemma.ai/resources/terms` through `LocalUriHandler`; it is the only intentional
  out-of-app navigation and no in-app WebView is added. Wrap the call in `runCatching` so a device
  with no browser handler cannot crash the screen; the notice text itself contains the URL.

### Setup surface and gates

New nested destination `AiSetup` (`@Serializable data object`) pushed with
`navigator.push(AiSetup)` from Settings, the Transform gate, and the Ask gate. It is not a bottom-bar
destination.

`ui/ai/AiSetupScreen` (stateless, `Scaffold` + top app bar with back, `contentWindowInsets =
WindowInsets(0.dp)`, vertical scroll, 16 dp margins):

1. Readiness card (`surfaceContainer`, 24 dp radius): state title + body + icon; tertiary accent for
   AI states, error role for failures. Test tag `ai_setup_state`.
2. Capability rows: Transform and Ask AI with Ready or blocker text. Test tags
   `ai_setup_capability_transform`, `ai_setup_capability_ask`.
3. Models section: total download size (`~728 MB`, derived from the two pinned sizes) and the
   "keep about 1.5 GB free" hint; one row per pack with name, version, size, state, and per-row
   progress (`LinearProgressIndicator` + `%` + bytes) while that role is downloading/verifying.
   Tags `ai_setup_model_llm`, `ai_setup_model_embedding`, `ai_setup_progress`.
4. License section: notice sentence, link, checkbox (when not accepted) or accepted row. Tags
   `ai_setup_license_notice`, `ai_setup_license_link`, `ai_setup_license_checkbox`.
5. Action area: primary `Download models` (emerald `primary`/`onPrimary`, 48 dp, disabled unless
   accepted and idle, hidden when both packs are `INSTALLED`), `Cancel download` while active,
   `Not now` secondary (pops). Tags `ai_setup_download`, `ai_setup_cancel`, `ai_setup_not_now`.
6. Error/blocked banner with localized reason, formatted required/available sizes, and `Try again`
   (`ai_setup_error`, `ai_setup_retry`). Copy must say notes are unchanged.

`ui/ai/AiSetupGate` (shared, stateless): compact `surfaceContainer` card with a short reason, the
capability state, `Set up AI`, and, when applicable, `Starting the on-device engine…` or an engine
error with `Try again`. Used by:
- `TransformScreen`: rendered between the top app bar and the preset header; shown only when the
  Transform capability is not ready, warming, or warm-up failed. `TransformActionBar` gains
  `enabled = state.canTransform && gate.actionEnabled`; while warming the button label becomes
  `Starting on-device engine…` and stays disabled.
- `AskAiScreen`: becomes stateless with `state` + `onOpenSetup`; the existing headline/body/on-device
  badge stay, and the gate card is shown above them whenever Ask is not ready. No question input.

`SettingsScreen`: the AI-readiness section shows the product state and the Models section gains an
`Open AI setup` `TextButton`; `backup_*` controls are unchanged. Test tag `settings_ai_setup`.

### UI, tokens, and accessibility

- Follow the existing palette only: `surfaceContainer`/`surfaceContainerHigh` surfaces, `tertiary`
  for AI accents, `primary`/`primaryContainer` for product actions, `error` for failures. Never use
  Material baseline lavender/pink and never communicate readiness by color alone (icon + text).
- Minimum 48 dp touch targets; checkbox rows use `Modifier.toggleable(role = Role.Checkbox)` and
  merged semantics; the progress bar exposes a state description with percent; the license link has
  a content description and full text; all icons are decorative or described.
- No fixed-height text containers; long model names ellipsize with full semantics; verify 320 dp and
  1.3x with the shell bottom bar visible.
- Test tags: `ai_setup_screen`, `ai_setup_state`, `ai_setup_capability_transform`,
  `ai_setup_capability_ask`, `ai_setup_model_llm`, `ai_setup_model_embedding`, `ai_setup_progress`,
  `ai_setup_license_notice`, `ai_setup_license_link`, `ai_setup_license_checkbox`,
  `ai_setup_download`, `ai_setup_cancel`, `ai_setup_not_now`, `ai_setup_error`, `ai_setup_retry`,
  `ai_gate_transform`, `ai_gate_ask`, `ai_gate_setup`, `ai_gate_warming`, `ai_gate_engine_error`,
  `ai_gate_retry`, `settings_ai_setup`.

### Strings (EN / ES)

Add to `values/strings.xml` and `values-es/strings.xml`; replace the `settings_intro` text because
setup now exists. Model names are not translated.

| Key | EN | ES |
| --- | --- | --- |
| `ai_setup_title` | AI setup | Configurar IA |
| `ai_setup_section_models` | Models | Modelos |
| `ai_setup_section_license` | License | Licencia |
| `ai_setup_state_notes_only` | AI is off | La IA está desactivada |
| `ai_setup_state_notes_only_body` | Notes work without AI. Download the on-device models to turn on Transform and Ask AI. | Las notas funcionan sin IA. Descarga los modelos en el dispositivo para activar Transformar y Preguntar a la IA. |
| `ai_setup_state_degraded` | AI is partly ready | La IA está lista en parte |
| `ai_setup_state_degraded_body` | Some AI actions need more setup. Everything runs on this device. | Algunas acciones de IA necesitan más configuración. Todo se ejecuta en este dispositivo. |
| `ai_setup_state_ready` | AI is ready | La IA está lista |
| `ai_setup_state_ready_body` | Transform and Ask AI can run offline on this device. | Transformar y Preguntar a la IA funcionan sin conexión en este dispositivo. |
| `ai_setup_state_warming` | Starting the on-device engine… | Iniciando el motor en el dispositivo… |
| `ai_setup_state_engine_failed` | The on-device engine could not start | El motor en el dispositivo no pudo iniciarse |
| `ai_setup_capability_transform` | Transform | Transformar |
| `ai_setup_capability_ask` | Ask AI | Preguntar a la IA |
| `ai_setup_capability_ready` | Ready | Lista |
| `ai_setup_blocker_language` | Needs the language model | Necesita el modelo de lenguaje |
| `ai_setup_blocker_embedding` | Needs the embedding model | Necesita el modelo de embeddings |
| `ai_setup_blocker_index` | Needs indexed notes | Necesita notas indexadas |
| `ai_setup_blocker_redownload` | Needs a re-download | Necesita volver a descargarse |
| `ai_setup_total_size` | About %1$s to download | Aproximadamente %1$s de descarga |
| `ai_setup_storage_hint` | Keep about 1.5 GB free while downloading and checking. | Mantén unos 1,5 GB libres durante la descarga y la comprobación. |
| `ai_setup_model_language` | Language model | Modelo de lenguaje |
| `ai_setup_model_embedding` | Embedding model | Modelo de embeddings |
| `ai_setup_model_not_downloaded` | Not downloaded | No descargado |
| `ai_setup_model_waiting` | Waiting | En espera |
| `ai_setup_model_downloading` | Downloading %1$s of %2$s | Descargando %1$s de %2$s |
| `ai_setup_model_verifying` | Checking the download… | Comprobando la descarga… |
| `ai_setup_model_installed` | Installed · %1$s | Instalado · %1$s |
| `ai_setup_model_failed` | Download failed | La descarga falló |
| `ai_setup_model_corrupt` | Download damaged. Download it again. | Descarga dañada. Vuelve a descargarla. |
| `ai_setup_retry` | Try again | Reintentar |
| `ai_setup_download` | Download models | Descargar modelos |
| `ai_setup_cancel` | Cancel download | Cancelar descarga |
| `ai_setup_not_now` | Not now | Ahora no |
| `ai_setup_storage_blocked` | Not enough free space: %1$s needed, %2$s available. | No hay espacio libre suficiente: se necesitan %1$s y hay %2$s disponibles. |
| `ai_setup_download_failed` | The models could not be downloaded. Check your connection and try again. Your notes are unchanged. | No se pudieron descargar los modelos. Revisa la conexión e inténtalo de nuevo. Tus notas no han cambiado. |
| `ai_setup_license_required` | Accept the Gemma Terms of Use to download the models. | Acepta los Términos de uso de Gemma para descargar los modelos. |
| `ai_setup_license_accept` | I accept the Gemma Terms of Use | Acepto los Términos de uso de Gemma |
| `ai_setup_license_accepted` | Gemma Terms of Use accepted | Términos de uso de Gemma aceptados |
| `ai_setup_license_link` | Gemma Terms of Use | Términos de uso de Gemma |
| `ai_setup_gate_setup` | Set up AI | Configurar IA |
| `ai_setup_gate_transform_blocked` | Transform needs the language model. | Transformar necesita el modelo de lenguaje. |
| `ai_setup_gate_ask_blocked` | Ask AI needs both models and indexed notes. | Preguntar a la IA necesita ambos modelos y notas indexadas. |
| `ai_setup_gate_engine_error` | The on-device engine could not start. | El motor en el dispositivo no pudo iniciarse. |
| `settings_open_ai_setup` | Open AI setup | Abrir configuración de IA |

Also add, with `translatable="false"` and byte-exact in both files:
`ai_setup_license_notice` = `Gemma is provided under and subject to the Gemma Terms of Use found at
gemma.ai/resources/terms`. `settings_intro` becomes "AI setup, backups, and local-only preferences."

## Data And Models

- New pure domain types under `domain/setup/` (`AiReadiness`, `AiCapability`, `AiReadinessBlocker`,
  `CapabilityReadiness`, `AiReadinessSnapshot`, `deriveAiReadiness`, `EngineWarmupPhase`,
  `EngineWarmupFailure`, `AiEngineWarmup`, `ModelSetup`, `LicenseAcceptanceStore`). No Android,
  ObjectBox, Hilt, or AI runtime imports.
- Add `fun PinnedModelPack.matchesInstalled(pack: ModelPack): Boolean` next to the existing pin
  helpers; it compares role, runtime, format, version, fileName, sizeBytes, sha256, sourceUrl, and
  license.
- `ModelPackRepository` gains `fun observeAll(): Flow<List<ModelPack>>`; `ModelPackRepositoryImpl`
  adds a revision counter bumped after every successful `upsert`/`delete` (same pattern as
  `TagRepositoryImpl`). `IndexManifestRepository` gains `fun observe(): Flow<IndexManifest?>`;
  `IndexManifestRepositoryImpl` bumps a counter after `upsert`.
- No entity, column, index, query, or `app/objectbox-models/default.json` change. `observeAll()` must
  emit the current rows immediately, like the other revision-counter flows.
- One new DataStore preferences file `ai_setup.preferences_pb` with the `gemma_terms_accepted_at`
  long. No ObjectBox table for acceptance.

## Files

Create:

- `app/src/main/kotlin/com/thoughts/app/domain/setup/AiReadiness.kt`
- `app/src/main/kotlin/com/thoughts/app/domain/setup/AiEngineWarmup.kt`
- `app/src/main/kotlin/com/thoughts/app/domain/setup/ModelSetup.kt`
- `app/src/main/kotlin/com/thoughts/app/domain/setup/LicenseAcceptanceStore.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/setup/ModelSetupCoordinator.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/setup/InstalledPackEngineWarmup.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/di/AiSetupModule.kt`
- `app/src/main/kotlin/com/thoughts/app/data/preferences/DataStoreLicenseAcceptanceStore.kt`
- `app/src/main/kotlin/com/thoughts/app/data/di/PreferencesModule.kt`
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiSetupUiState.kt`
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiSetupViewModel.kt`
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/AiSetupScreen.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/AiSetupRoute.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/AiReadinessSummary.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/ModelPackRow.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/LicenseAcceptanceSection.kt`
- `app/src/main/kotlin/com/thoughts/app/ui/ai/AiSetupGate.kt`
- `app/src/test/kotlin/com/thoughts/app/domain/setup/AiReadinessTest.kt`
- `app/src/test/kotlin/com/thoughts/app/feature/ai/AiSetupViewModelTest.kt`
- `app/src/test/kotlin/com/thoughts/app/feature/ai/FakeModelSetup.kt`
- `app/src/test/kotlin/com/thoughts/app/feature/ai/FakeAiEngineWarmup.kt`
- `app/src/test/kotlin/com/thoughts/app/feature/ai/FakeLicenseAcceptanceStore.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/setup/ModelSetupCoordinatorTest.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/setup/InstalledPackEngineWarmupTest.kt`
- `app/src/test/kotlin/com/thoughts/app/data/DataStoreLicenseAcceptanceStoreTest.kt`
- `app/src/androidTest/kotlin/com/thoughts/app/ai/AiTestEntryPoint.kt`
- `app/src/androidTest/kotlin/com/thoughts/app/ai/AiSetupTest.kt`
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AiSetupScreenshotTest.kt`

Modify:

- `app/src/main/kotlin/com/thoughts/app/NavigationKeys.kt` - add `@Serializable data object AiSetup`.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` - resolve `AiEntryPoint` once, create
  `AiSetupViewModel` for the Transform, Ask AI, Settings, and AiSetup entries, push `AiSetup`, pass
  gate state to Transform/Ask, and render the setup route.
- `app/src/main/kotlin/com/thoughts/app/domain/model/PinnedModelPack.kt` - add `matchesInstalled`.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/ModelPackRepository.kt` and
  `IndexManifestRepository.kt` - add the observation methods.
- `app/src/main/kotlin/com/thoughts/app/data/repository/ModelPackRepositoryImpl.kt` and
  `IndexManifestRepositoryImpl.kt` - revision-counter flows.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformScreen.kt` + `TransformRoute.kt` -
  gate parameter, disabled/warming action label.
- `app/src/main/kotlin/com/thoughts/app/ui/askai/AskAiScreen.kt` - stateless readiness gate.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/SettingsScreen.kt` +
  `BackupSettingsRoute.kt` - readiness line, `Open AI setup`, unchanged backup controls.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` - the table above plus
  `settings_intro`.
- `app/src/test/kotlin/com/thoughts/app/ai/download/FakeModelPackRepository.kt` - implement
  `observeAll()` (others may need no change).
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt` - seed a ready LLM
  pack before the Transform handoff, add the setup/back case, clean AI setup state.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt` and
  `TransformSelectionScreenshotTest.kt` - updated screen signatures and gate/readiness fixtures.
- `app/src/screenshotTestDefaultDebug/reference/` - regenerated/new references only.
- `ARCHITECTURE.md`, `CONTEXT.md`, `DESIGN.md`, `docs/domain-model.md`,
  `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`.
- `PROGRESS.md`, `feature_list.json` - implementer/validator evidence only.

Do not modify `app/objectbox-models/default.json`, `AndroidManifest.xml`, `app/build.gradle.kts`,
`gradle/libs.versions.toml`, backup rules, `init.sh`, or any note/editor/search/indexing source.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - new "AI Setup and Readiness" section covering the `domain/setup` ports,
  the pure derivation and its index marker contract, the application-scoped `ModelSetupCoordinator`,
  the `InstalledPackEngineWarmup` handshake (no model load yet), the DataStore preference, the
  `AiSetup` nested route, the gate surfaces, and the new repository observation flows. Extend
  "Verification Surfaces" with the new suites.
- `CONTEXT.md`: update - make `AI Readiness` capability-aware (Transform needs the language pack;
  Ask needs both packs and a usable index), state that the product state is `READY` only when every
  capability is ready, and add the transient engine warm-up state to the vocabulary. Keep
  `Notes-Only Mode` as is.
- `docs/domain-model.md`: update - extend the AI Readiness state rules with the capability matrix,
  the index usability marker, the warm-up phases and failures, license acceptance storage, and the
  setup session ownership/lifecycle; add the "Set up AI models" scenario and the edge cases (stale
  pack, cancelled download, process kill, missing browser).
- `docs/technical-discovery.md`: update - record the readiness derivation inputs/flows, the
  coordinator and application-scope decision, the warm-up handshake seam for the later loader, the
  DataStore file/key, and the screenshot/instrumented coverage. Remove the "no caller" wording for
  the download engine.
- `docs/risks-and-open-questions.md`: update - resolve the "Model Download Has No Background
  Lifecycle" owner to this slice and state the remaining process-kill limit, add the
  handshake-only-warm-up risk, the product-`READY`-needs-embedding-pipeline note, the metered-network
  (no Wi-Fi detection) note, and the "tests must never start a download" rule.
- `DESIGN.md`: update (small) - add the "starting the on-device engine" state to the Model Setup
  progress states and note that the readiness card is capability-aware; no new component is
  introduced.
- `AGENTS.md`, `CONSTRAINTS.md` (absent), `docs/build-brief.md`, `docs/user-and-access-model.md`: not
  needed - workflow, startup path, product scope, and access model do not change.

## Implementation Plan

1. Load the required skills; run `./init.sh` from Git Bash and record the green baseline and the
   source revision.
2. Add the pure readiness derivation and the `matchesInstalled` pin helper with JVM tests covering
   the full matrix (no rows, LLM only, both, index usable, corrupt/failed rows, duplicate roles).
3. Add the observation methods to `ModelPackRepository` and `IndexManifestRepository` (revision
   counters, immediate first emission) and update `FakeModelPackRepository`.
4. Add `ModelSetup`/`LicenseAcceptanceStore`/`AiEngineWarmup` ports and their `ai/setup` and `data/`
   implementations; wire `AiSetupModule` and `PreferencesModule`. Test the coordinator (LLM then
   embedding, stop on failure, single-flight, cancel), the warm-up (warm, not installed, stale pack,
   idempotence), and the DataStore store (default false, accept, clear, re-read from disk).
5. Add `AiSetupUiState`/`AiSetupViewModel`/`AiEntryPoint` with JVM tests for combined state, license
   gating, download commands, progress mapping, retry, cancel, and warm-up preparation.
6. Add the `AiSetup` NavKey and the setup screen/route with the documented sections, test tags, and
   EN/ES strings.
7. Wire the gates into Transform and Ask, and the readiness line plus `Open AI setup` into Settings;
   keep the shell insets and bottom bar unchanged.
8. Update `AppNavigationTest` (seed a ready LLM pack before the Transform handoff, add the Settings ->
   setup -> back case) and add `AiSetupTest` (notes-only, license gate, degraded, ready, warming via
   state-only rendering, Ask gate) plus the AI test entry point cleanup.
9. Add screenshot previews (notes-only, license gate, downloading, failed, degraded, ready, warming,
   320 dp/1.3x) and regenerate references; run unit, connected, screenshot, and lint verification.
10. Update the durable docs and record evidence; leave `feature_list.json` status and acceptance to
    the implementer/validator flow.

## Implementation Tasks

- [x] Run `./init.sh` and record the green baseline plus the source revision.
- [x] Add `AiReadiness`/`AiCapability`/`AiReadinessBlocker`/`AiReadinessSnapshot` and the pure
      `deriveAiReadiness`, with the full matrix covered by `AiReadinessTest`.
- [x] Add `PinnedModelPack.matchesInstalled` and its tests.
- [x] Add `ModelPackRepository.observeAll()` and `IndexManifestRepository.observe()` with
      revision-counter implementations and immediate first emission; update the fake.
- [x] Add the `ModelSetup`, `LicenseAcceptanceStore`, and `AiEngineWarmup` ports plus
      `ModelSetupCoordinator`, `InstalledPackEngineWarmup`, and `DataStoreLicenseAcceptanceStore`;
      wire Hilt providers.
- [x] Add coordinator, warm-up, and DataStore tests.
- [x] Add `AiSetupUiState`, `AiSetupViewModel`, and `AiEntryPoint` with JVM tests for state,
      license gating, download commands, progress, retry, cancel, and warm-up.
- [x] Add the `AiSetup` route and the setup screen sections (readiness, capabilities, models,
      license, actions, errors) with test tags and EN/ES strings.
- [x] Gate the Transform action and the Ask AI surface, including the warming and engine-error
      states; keep the shell insets single-owner.
- [x] Add the Settings readiness line and `Open AI setup` entry.
- [x] Update `AppNavigationTest`, add `AiTestEntryPoint`/`AiSetupTest`, and never start a real
      download in tests.
- [x] Add screenshot previews and regenerate references (changed/new PNGs only).
- [x] Run unit, connected, screenshot, lint, schema, and whitespace verification; capture evidence.
- [x] Update `ARCHITECTURE.md`, `CONTEXT.md`, `DESIGN.md`, `docs/domain-model.md`,
      `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, and
      `feature_list.json` (status `passing` only, with evidence; `accepted` belongs to the
      orchestrator).

## As-Built Notes

Implemented on the `ai-readiness-states` worktree from `72cc6a6` (plus the planner spec) on
`2026-11-09`. Deviations and additions to the plan, all within scope:

- `AiSetupViewModel` adds `setLicenseChecked(Boolean)` so the checkbox is local UI state and
  `downloadAll()` can enforce acceptance itself. `acceptLicense()` remains a public idempotent
  command; the screen starts the session through `downloadAll()`.
- `ModelPackRowStatus` adds `RETRYING` and the strings add `ai_setup_model_retrying` and
  `ai_setup_notes_unchanged`, because the `Retrying` engine status has no byte progress and the error
  banner must state that notes are unchanged for both storage and download failures.
- `AiSetupTest` imports the production `AiEntryPoint` instead of declaring an `androidTest`-only
  entry point: Hilt does not register entry points declared only in `androidTest`, and an existing
  debug-only entry point already documents that constraint. The helpers live in
  `androidTest/.../ai/AiTestEntryPoint.kt`; `clearAiSetup()` deletes every model-pack row, clears the
  license record, and resets the single index manifest to a blank row because
  `IndexManifestRepository` has no delete.
- Instrumented `TransformSelectionTest` also seeds the exact installed language pack before its prompt
  handoff and waits for the action to become enabled; without it the new gate correctly blocks the
  handoff.
- `DataStoreLicenseAcceptanceStoreTest.clearReturnsToFalse` uses an in-memory `DataStore<Preferences>`
  for the clear mapping because the AndroidX file storage on the Windows host JVM cannot rename over
  an existing preferences file (an environment-only limitation); the default, accept, and reopen
  cases still use a real temporary `PreferenceDataStoreFactory` file.
- The notice string in `values-es/` carries `tools:ignore="Untranslatable"` to keep the required
  verbatim `translatable="false"` sentence without a new lint warning.
- `AiSetupScreen` renders the total remaining size from the compiled pins, so the row exists before
  the first pack row is written.

Verification for this as-built state is recorded in `feature_list.json` and `PROGRESS.md`.

## Test Plan

JVM (no emulator, no network, no model file):

- `AiReadinessTest`: the matrix above, including `CORRUPT`/`FAILED`/missing rows, embedding-only,
  duplicate rows, null manifest, manifest with blank `embeddingModelId`, manifest with
  `hnswIndexVersion == 0`, and a fully usable manifest; blocker order.
- `AiSetupViewModelTest` (fake setup/warm-up/license/fakes over the fake repositories):
  - resolves `NOTES_ONLY`, `DEGRADED` (LLM only, both packs but no index), and `READY`;
  - `downloadAll()` does nothing before acceptance and calls the fake setup exactly once after;
  - acceptance is persisted once, and a second tap while `sessionActive` is ignored;
  - `Downloading`/`Verifying`/`Retrying` map to the right row, percent, and label;
  - `BlockedInsufficientStorage`, `Failed`, and `Corrupt` map to error copy with retry;
  - `Cancel download` calls the fake cancel;
  - `prepare(TRANSFORM)` is called only when Transform is ready, and the warming/failed phases
    disable the action; a second visit does not rerun the fake.
- `ModelSetupCoordinatorTest` (real `ModelPackDownloader` + `FakeModelPackHttpClient` +
  `FakeModelPackRepository` + temporary file store + zero-delay `RetryPolicy` + test scope): LLM then
  EMBEDDING; embedding skipped when the LLM fails; single-flight; cancel cancels the job and the
  engine keeps the partial.
- `InstalledPackEngineWarmupTest`: warm for exact pinned rows (Transform needs only the LLM; Ask
  needs both), `NOT_INSTALLED` for a missing/non-installed row, `STALE_PACK` for a version/file
  name/size/SHA/runtime/format mismatch, idempotent second `prepare`, and `Cold` before any call.
- `DataStoreLicenseAcceptanceStoreTest` (temp-file `PreferenceDataStoreFactory`): default false,
  `accept` emits true, value survives reopening the file, `clear` returns to false.
- Existing suites stay green, including `ModelPackDownloaderTest`, `PinnedModelPacksTest`, and the
  note/transform suites.

Instrumented Compose (assigned device via `ANDROID_SERIAL`):

- `AiSetupTest`:
  - `notesOnlyStateShowsSetupAndBlocksAi` - setup shows "AI is off", both packs not downloaded, and
    Transform/Ask gates appear;
  - `licenseMustBeAcceptedBeforeDownload` - download disabled, then enabled after checking; do **not**
    tap the enabled download button;
  - `acceptanceIsRememberedAcrossScreens` - accept, navigate away and back, no checkbox, download
    still enabled;
  - `installedPacksShowDegradedAndReadyStates` - seed exact pinned INSTALLED rows and assert
    "AI is partly ready", Transform ready, Ask blocked by the index;
  - `settingsOpensSetupAndBackReturns` - Settings -> setup -> back.
- `AppNavigationTest`: Transform handoff now seeds a ready LLM pack first; add the AI setup push/pop
  case; keep recreation and system-back coverage.
- `clearAiSetup()` in `AiTestEntryPoint` deletes all `ModelPack` rows and clears the license record in
  `@Before`/`@After`, so suites never share state and never trigger a download.

Screenshot (`AiSetupScreenshotTest`): notes-only with license gate, license-required disabled
action, LLM downloading with progress, failed with retry, degraded with Ask blocked, ready, warming
gate on Transform, and 320 dp/1.3x. Regenerate references and commit changed/new PNGs only.

## Verification

Run from the repo root with Git Bash; redirect Gradle output to a log, read the tail, and apply a
600 s timeout at the call site (not the Windows `timeout` utility). Do not start, wipe, or
reconfigure an emulator; use the assigned device via `ANDROID_SERIAL`.

- `./init.sh` - startup gate; expect `Baseline verification passed.` and `BUILD SUCCESSFUL`.
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` - expect green with the new
  `AiReadinessTest`, `AiSetupViewModelTest`, `ModelSetupCoordinatorTest`,
  `InstalledPackEngineWarmupTest`, `DataStoreLicenseAcceptanceStoreTest`, and the existing suites.
  The run must stay offline: no socket, no model download.
- `bash scripts/gw.sh :app:connectedDebugAndroidTest` with the assigned device - expect
  `AiSetupTest` plus the updated `AppNavigationTest` and the existing notes/tag/search/transform
  suites at 0 failures. Tests must not start a download.
- `bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite` then
  `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` - expect the new AI setup
  previews plus updated AppShell/Transform references, comparison green.
- `bash scripts/gw.sh :app:lintDebug` - expect 0 errors and no new warnings from the new sources.
- `git diff --exit-code -- app/objectbox-models/default.json` - schema baseline unchanged despite the
  repository observation additions.
- `git diff --check` - whitespace clean.
- Scope guards: `rg "import com\.thoughts\.app\.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature`
  must not add new violations for the AI setup ViewModel (it may import nothing from `ai`/`data`);
  `rg "ModelPackDownloader" app/src/main/kotlin/com/thoughts/app/feature` must return no match;
  confirm no `AndroidManifest.xml`, `app/build.gradle.kts`, or `gradle/libs.versions.toml` change.
- No persistent E2E framework exists (no UI Automator/Appium), and `init.sh` must stay non-blocking;
  Compose instrumented tests plus the screenshot suite are the flow-level coverage.

## Evidence To Capture

- `./init.sh` exit status and the `Baseline verification passed.` line, with the source revision or
  working-tree state.
- Unit suite totals and the new suite names with per-suite test counts.
- `AiReadinessTest` output naming the matrix cases (notes-only, LLM-only, both packs/no index, ready,
  corrupt/failed, duplicate/missing rows).
- `AiSetupViewModelTest` output proving license gating, single download session, progress mapping,
  retry/cancel, and per-capability warm-up preparation.
- `ModelSetupCoordinatorTest` output proving LLM -> EMBEDDING order, skip-on-failure, single-flight,
  and cancellation.
- `InstalledPackEngineWarmupTest` output proving `Warm`, `NOT_INSTALLED`, `STALE_PACK`, and
  idempotence.
- `DataStoreLicenseAcceptanceStoreTest` output proving persistence across a reopened store.
- Connected XML counts naming `AiSetupTest` cases and the updated `AppNavigationTest` cases.
- Screenshot comparison output and the committed reference paths.
- Lint result (0 errors; list any new warnings).
- `git diff --exit-code -- app/objectbox-models/default.json` and `git diff --check` exit codes.
- Confirmation that no inference, model load, embedding, indexing, WorkManager, permission, schema,
  dependency, manifest, backup, or `init.sh` change was introduced.
- The verbatim notice sentence in both `strings.xml` files (marked `translatable="false"`).
- `feature_list.json` evidence and the `PROGRESS.md` session log, including any deviation from this
  spec.

## Risks And Open Questions

- **Warm-up loads no model by design.** The production handshake validates the installed row against
  the compiled pin; it does not prove load latency. The first inference feature must replace the
  binding behind `AiEngineWarmup` and keep the same visible `Warming -> Warm/Failed` contract. Until
  then, the on-device warming window is usually sub-frame and is proven by state, VM, and screenshot
  tests, not by a multi-second observation.
- **Product `READY` is unreachable until `embedding-pipeline`.** No writer sets `embeddingModelId` /
  `hnswIndexVersion`, so Ask stays `INDEX`-blocked and the product state stays `DEGRADED` after a
  successful install. This is the accepted capability-aware reading; the copy must say "partly
  ready", not "error". If the product owner wants `READY` at model-tier only, that is a separate
  decision recorded in `CONTEXT.md`.
- **Download lifecycle.** The application-scoped coordinator survives screen changes but not process
  death; there is still no background progress or completion signal. A killed process resumes from
  the partial on the next setup visit.
- **Metered networks.** The UI recommends Wi-Fi but cannot detect the connection type; no
  `ACCESS_NETWORK_STATE` is added and the engine does not enforce a constraint.
- **License acceptance is local and irreversible in-app.** It is cleared only by uninstall/clear
  data; the terms copy is English legal text marked non-translatable. A future terms revision would
  need a versioned acceptance key.
- **Terms link leaves the app.** `LocalUriHandler` opens the browser; there is no in-app WebView and
  no offline copy of the full terms in the APK (they remain in the repository under
  `model-packs/GEMMA_TERMS.md`).
- **Gating the Transform action changes accepted behavior.** `AppNavigationTest` and the Transform
  screenshot previews must seed/construct ready readiness; forgetting this makes the prompt handoff
  unreachable.
- **Instrumented tests must never press the enabled download button.** A real 728 MB download in CI
  must be prevented by review and by asserting the button state instead of clicking it.

## Handoff

- Implementer: follow this spec task-by-task, keep the slice bounded to readiness, setup UI, gating,
  license acceptance, download orchestration, and warm-up state. Do not add inference, embeddings,
  indexing, background work, or a model load. Update durable docs and record evidence; set
  `feature_list.json` to `passing` only.
- Validator: check the readiness matrix, the capability-aware gates, the license-before-download
  invariant (both UI and ViewModel), the single download session, the warm-up contract and its
  no-model-load limitation, the DataStore persistence, the schema/whitespace guards, the EN/ES
  strings (verbatim notice), and the documented durable-doc updates. Confirm instrumented tests never
  start a network download and that `feature`/`ui` boundaries were not violated.

## Validator Checklist

- [ ] Implementer and validator loaded `testing-setup`, `navigation-3`, `edge-to-edge`, and
      `jetpack-compose-performance`.
- [ ] `deriveAiReadiness` is pure, total, and matches the rules table; Transform never depends on the
      embedding pack or the index; Ask requires both packs and the index marker.
- [ ] Product-level `NOTES_ONLY` / `DEGRADED` / `READY` and the transient `WARMING` state are all
      reachable and rendered.
- [ ] License acceptance is required before the first download in both the UI and the ViewModel,
      persists in DataStore, and shows the verbatim notice plus link.
- [ ] The setup surface is reachable from Settings and from every disabled AI action; the Download,
      Cancel, Retry, and Not now actions behave as specified.
- [ ] A download session downloads the LLM before the embedding pack, is single-flight, survives
      leaving the screen, and is cancelled by `Cancel`.
- [ ] The Transform AI action and the Ask AI surface are disabled with a reason and a setup CTA; the
      warming state is visible before the action is enabled and the engine failure has a retry path.
- [ ] `ModelPackRepository.observeAll()` / `IndexManifestRepository.observe()` emit immediately and
      the ObjectBox schema file is byte-identical.
- [ ] No model load, inference, embedding, indexing, WorkManager, new dependency, permission,
      manifest, backup, or `init.sh` change.
- [ ] `feature`/`ui` do not import `ai` or `data`; the downloader is reached only through
      `domain/setup` ports.
- [ ] EN/ES strings exist for every new string, the notice sentence is byte-exact and
      non-translatable, and test tags/semantics are complete.
- [ ] Unit, connected, screenshot, lint, schema, and whitespace verification ran with captured
      evidence; no test starts a real download.
- [ ] `ARCHITECTURE.md`, `CONTEXT.md`, `DESIGN.md`, `docs/domain-model.md`,
      `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, and
      `feature_list.json` reflect the implemented behavior.
