# Feature Implementation Spec: Basic AI index controls in Settings

## Source Feature

- `id`: `ai-settings-and-diagnostics`; `area`: `settings`; source: `feature_list.json`.
- Status: `not_started`; dependencies `ai-readiness-states` and `hnsw-semantic-retrieval` are accepted.
- Worktree `../my_thoughts-worktrees/ai-settings-and-diagnostics`, branch
  `feature/ai-settings-and-diagnostics`, issue42; base `10d8c2d13732423d41c2ae23056c074a39feb5a2`.
- Parent startup: `timeout 600 bash ./init.sh` passed20s, exit0, raw
  `C:/Users/JP/AppData/Local/Temp/thoughts-settings-baseline.log`. Do not repeat unchanged baseline.

## Goal And Job Story

When my library's index is incomplete or failed, I want Settings to explain model/index readiness,
show meaningful progress and let me explicitly rebuild it while notes remain usable. Extend the
existing Settings screen with real model information, live index counts/timestamps and a normal
manual full-library rebuild; do not mistake scheduling work for having indexed notes.

## Non-Goals And Successor Boundary

- Advanced diagnostics, score inspectors, debug export, benchmarks, expanded logs or new model work.
- Deferred answer saving and saved-note provenance UI; existing stored origin/AI Sources remain intact.
- Semantic grounding/output-language acceptance: engineering READY still proves no model quality.
- `index-rebuild-and-resilience` retains process-kill/startup recovery, durable resume/retry and
  corruption/missing-file/storage-full fault-recovery scenarios. Do not implement that campaign here,
  remove its requirements, or promise restart recovery from this normal manual operation.
- No schema/dependency/manifest/pin changes, cloud work, global index deletion or note-content mutation.

## Relevant Skills

- `.agents/skills/navigation-3/SKILL.md`: existing nested Settings/setup routes, entry ViewModel
  retention and application-owned work independent of destination lifetime; no navigation migration.
- `.agents/skills/edge-to-edge/SKILL.md`: expanding Settings LazyColumn and progress/actions while
  preserving existing root/destination inset ownership and large-font reachability.
- Runtime adapters remain unchanged. MediaPipe embedding is reused through its domain port; do not
  follow unrelated CompiledModel/runtime-install examples or add another inference dependency.

## Users And Permissions

One local device owner. Existing setup/license/download flow remains the only network-capable path;
Settings observation never loads native models/downloads. Explicit rebuild may load the installed
embedding model only, never the LLM. No new permissions or accounts.

## Acceptance Scenarios

### 1. Truthful Settings overview

Given any installed/missing/failed model combination and mixed active-note states, when opening
Settings, then preserve capability readiness and setup navigation, display both pack versions/statuses,
active nonblank note index counts and last successful full rebuild/last index activity when present.
Counts distinguish pending, indexing/chunked, indexed and failed; blank-body notes are excluded from
retrievable-note totals, deleted notes from all active counts. Null timestamps say not yet/never.
A positive manifest marker alone never means every note is indexed. Observing loads no model.

### 2. Successful normal rebuild

Given installed usable embedding pack and an existing library, including already INDEXED notes,
when tapping Reindex, then one application-owned run snapshots eligible note ids/revisions and
rebuilds their chunks and embeddings through production stages. Show processed/total and indexed,
failed and changed/deleted counts. Progress advances on actual terminal stage outcomes, not enqueue.
Repeated taps are single-flight, no duplicate run. Empty library completes with no-work feedback.
Only a successful unchanged complete snapshot may update lastFullIndexAt; preserve other markers.

### 3. Setup blocker and ordinary failure

Given absent/mismatched embedding metadata or missing/incorrect-size local model, when requesting
rebuild, then explain setup required and offer existing AI setup; no destructive work, native load
or automatic download. LLM absence alone must not block embedding rebuild; an absent index must
not block its own rebuild. If an ordinary stage/repository/observation failure occurs, then show
localized actionable retry/setup feedback, finish the run honestly and leave notes usable.
No exception may leave a perpetual busy state or expose exception text containing note content.

### 4. Navigation, recreation and cancellation

Given an active run, when leaving Settings or rotating, then work continues within the process;
returning observes the same run/progress. Clearing the Settings ViewModel does not cancel work.
An explicit Cancel promptly shows CANCELLING, stops only this run cooperatively, and reaches
CANCELLED after safe stage cleanup; reject new starts until that ownership is released. Completed
index changes are retained, unfinished states
are honest and retry remains possible. Cancel must not cancel editor/per-note background work.
Process death loses this transient run; durable note/index states remain for the successor recovery.
Completion has a short atomic admission boundary after successful final snapshot comparison.
Cancel admitted before that boundary wins and preserves the previous full-rebuild marker. Once
completion wins admission, its manifest commit finishes and the run ends COMPLETED (or typed
FAILED if the commit fails); a later Cancel cannot relabel that committed run CANCELLED. The
admission monitor is never held across suspending repository IO.

### 5. Concurrent note edits, deletes and background work

Given automatic editor chunk/embedding requests while a manual rebuild runs, then serialize the
shared stage operations so an obsolete worker cannot replace the manual pass's chunks/vectors.
Retain body-CAS and chunk identity guards. Changed/deleted snapshot notes finish as superseded/skipped,
never overwrite user content or loop until a moving library stabilizes. New notes belong to later
normal scheduled work. Always end the finite captured batch; do not claim a full rebuild timestamp
if revisions/membership changed or any note failed/skipped. No global database reset or cancellation
of unrelated WorkManager requests is allowed. Existing scheduling REPLACE/KEEP behavior remains.

### 6. Existing Settings functions and accessibility

Given models/index panels, when using Back/setup/export/import, then existing routes and backup
behavior remain usable. Prevent a backup import/export operation and manual rebuild from starting
concurrently through this Settings surface; recheck guards on SAF result delivery. Notes can still
be created/edited/read while indexing. EN/ES copy, 48dp actions, textual failure states, polite terminal
announcements and scrollable 320dp/1.3x/2x layouts keep Reindex/Cancel/Retry reachable in light/dark.

## Repository Research

Required AGENTS/CONTEXT/PROGRESS/feature list and build-brief/domain/technical/risks/DESIGN/ARCHITECTURE
were inspected. Current AGENTS explicitly overrides older docs that still mention deferred Save and
saved-note provenance. Main paths below are under `app/src/main/kotlin/com/thoughts/app/`:

- `ui/settings/SettingsScreen.kt`: readiness rows and setup action exist; Models/Index are placeholders;
  Data export/import is implemented in the same scrollable screen.
- `ui/settings/BackupSettingsRoute.kt`: AiSetup state collection, SAF launchers and local busy feedback;
  reuse its behavior while adding a focused index-settings ViewModel/route inputs.
- `feature/ai/AiSetupViewModel.kt`, `AiSetupUiState.kt`, `AiEntryPoint.kt`, `Navigation.kt`: observed
  model/manifest readiness, per-pin version rows and nested entry/factory composition patterns.
- `domain/index/{ReindexScheduler,EmbeddingScheduler}.kt`: asynchronous per-note fire-and-forget ports,
  no full-library operation, no completion/progress API. Do not drive completion from their return.
- `ai/indexing/{InProcessReindexScheduler,IndexNoteUseCase,EmbedNoteUseCase}.kt`, `ai/di/IndexingModule.kt`:
  one chunk drain, CHUNKED then scheduled embeddings, current-body CAS and returned typed outcomes.
- `ai/work/{WorkManagerEmbeddingScheduler,EmbeddingWorkCoordinator,EmbeddingWorker,EmbeddingWorkNames,
  EmbeddingPackPreflight}.kt`: per-note REPLACE, backlog KEEP/50 limit, worker preflight and3 attempts;
  background embedding can overlap chunking today. Rebuild must cover the whole snapshot, not backlog50.
- `domain/repository/{NoteRepository,IndexManifestRepository,EmbeddingRepository}.kt`,
  `data/repository/NoteRepositoryImpl.kt`, `domain/model/IndexManifest.kt`: reactive active notes,
  atomic manifest transform, lastFullIndexAt reserved, note-state observation invalidated after writes.
- Existing JVM index/use-case/work coordinator/repository tests, instrumented
  `EmbeddingWorkSchedulingTest`, AiSetup/navigation tests and Settings/setup screenshot infrastructure.

## Technical Approach

1. Add `domain/index/LibraryReindexer.kt`: domain-only observable immutable run state (phase, fixed
   total, processed/indexed/failed/superseded counts, typed failure), start/cancel methods. Singleton
   implementation in `ai/indexing/LibraryReindexCoordinator.kt` uses the existing ApplicationScope,
   not a screen scope. Single-flight admission is atomic and all terminal/error paths release it.
2. Add a small shared stage runner/lock in `ai/indexing` and wire both automatic chunk scheduling,
   EmbeddingWorker embedding execution and manual per-note chunk+embed sequence through it. One
   application-scoped Mutex is a simple acceptable choice; release between manual notes. Call raw
   existing use cases inside its critical section to avoid nested-lock deadlocks. Saves themselves
   never acquire this stage lock. Do not run a second competing indexing pipeline.
3. Manual preflight validates embedding pin/installed row/local file size via existing
   EmbeddingPackPreflight before changing index state. Reuse IndexNoteUseCase then EmbedNoteUseCase
   directly inside the coordinated per-note sequence, awaiting outcomes; do not enqueue then guess
   completion. Existing automatic WorkManager work keeps its policy/preflight/retry behavior.
4. Capture active nonblank id/body/title/updatedAt revisions in deterministic id order on a background dispatcher.
   Before/after each note, compare current active revision with the snapshot; skip changed/deleted ones,
   preserving CAS behavior. Continue after a per-note ordinary failure with accurate counters; setup
   becoming unavailable stops remaining work with actionable status, not unbounded repeated failures.
   Bound the run by snapshot membership, not an invented50-note cap. Blank/deleted notes are not targets.
5. After all notes succeed, compare the current eligible library ids/revisions again. Only if it still
   matches and all are INDEXED write lastFullIndexAt via atomic manifest.update, preserving current
   field ownership. Describe it as completion of this snapshot, not permanent coverage. Empty no-op,
   cancellation, failure or supersession never advances it. No lexical marker fabrication: lexical
   metadata remains computed on demand; rebuilding chunks replaces their embeddings transactionally.
6. Add `feature/settings/IndexSettingsViewModel.kt` + immutable presentation state combining active-note
   state counts, manifest timestamp and singleton run state. Preserve existing AiSetup readiness/model
   rows rather than duplicating readiness logic. Counts/aggregation run off main when needed. Catch
   source observation errors into retryable UI state; do not retain bodies/titles in presentation/logs.
7. Expose only the domain port through AiEntryPoint; root creates the Settings ViewModel with factory.
   Extend BackupSettingsRoute/SettingsScreen parameters; preserve backup launchers and setup callbacks.
   Single-run Cancel affects only its own Job. No whole WorkManager cancelAllWork or database wiping.
8. Errors map to fixed localized categories (setup required, indexing/storage operation failed, retry),
   never raw messages. Readiness is installed/index capability, not semantic model qualification.

## Expected File Changes

- New domain LibraryReindexer/run state and ai coordinator/shared stage runner.
- Modify IndexingModule, EmbeddingWorker/its entry point and AiEntryPoint/Navigation composition only
  as needed to route existing stages through shared coordination; preserve model preflight/retries.
- New feature/settings IndexSettingsViewModel/state; modify SettingsScreen/BackupSettingsRoute and
  EN/ES strings/plurals. No new user-visible route, model control or unrelated Settings implementation.
- JVM coordinator/state/manifest/integration tests; instrumented model-free Settings flow tests and
  narrow debug-only injectable host if needed; update Settings previews/references intentionally.

## Visual Design Impact

Follow DESIGN Settings AI Readiness/Models/Index sections. Display live counts, readable last activity
and last full rebuild, inline progress/Cancel, setup-required and retryable error/no-work/completion.
Keep UI technical detail limited to actionable model versions/index state; no score/log dashboard.
Use existing LazyColumn contentPadding and consumed root insets; no additional system-bar padding.
No design asset required, theme overhaul, Appearance/About implementation or provenance badge.

## Durable Documentation Impact

- ARCHITECTURE: update observable manual run/shared stage ownership and domain/UI dependency direction.
- domain/technical docs: normal rebuild, snapshot/progress/cancel/timestamp semantics and stage locking.
- risks: remove normal manual-rebuild gap only after implemented, retain startup/kill/damaged index/
  storage fault recovery successor and semantic-quality blockers. Avoid claiming durable resume.
- feature_list/PROGRESS: selected feature evidence/fingerprint and exact next validation handoff.
- AGENTS/CONSTRAINTS/init: no changes needed; no workflow/pin/schema or new global constraints file.

## Implementation Tasks

1. [x] Add domain run contract and shared stage coordinator, preserving editor/worker scheduling tests.
2. [x] Implement preflighted finite snapshot rebuild/cancel with typed outcomes and truthful timestamps.
3. [x] Add Settings state/model/index/error controls and guarded backup/setup/navigation integration.
4. [x] Add deterministic production-stage/storage and UI/lifecycle coverage, then references/verification.
5. [x] Update durable docs/evidence; implementer reports passing, independent validator decides acceptance.

## Verification Plan

- Every Gradle invocation: `timeout 600 bash scripts/gw.sh <tasks> > <log> 2>&1`; inspect tail/raw XML.
  Parent startup passed; init remains non-blocking and must not start services. Avoid duplicate assemble
  when post-change tests compile the variant; packaging separately only if needed for device install.
- `:app:testDebugUnitTest`: real temporary ObjectBox + deterministic768-float fake TextEmbedder,
  real chunk/embed stages. Assert current chunks/vectors/HNSW markers, no note/body/title/timestamp/tag/
  provenance mutation, full timestamp field preservation, null/empty/blank totals and >50-note snapshot.
- Coordinator tests: duplicate start, awaited stage progress (not queue admission), preflight failure
  before writes/native calls, per-note exception/finally, cancel at chunk/embed boundaries, restart
  after Cancel, edit/delete/new-note supersession, worker/editor/manual serialization and lock release.
- ViewModel tests: all index states/model readiness combinations, manifest updates, observation error/
  Retry, no native load from observing, app-owned run retention after screen ViewModel clears.
- `:app:connectedDebugAndroidTest` serial on parent-assigned emulator (parent inventory currently5554/
  5556; reservation5556 may be used after confirming availability/ANDROID_SERIAL). No physical phone.
  Add Settings tests for setup/index counts, start/progress/Cancel/completion/Retry, rapid start taps,
  rotation and leaving/returning, Back/setup navigation and existing backup controls/SAF guard.
  Default device tests remain model-free: debug-only fake port or controller with scripted embedder,
  real-stage correctness separately proven in persistence tests. Never weaken production preflight.
- `:app:lintDebug`, update then `:app:testDebugScreenshotTestDefaultTestSuite`; inspect intentional new
  populated/indexing/failure/no-work/light/dark/320dp1.3x/2x Settings PNGs. Commit changed references.
- Existing EmbeddingWorkSchedulingTest, index/use-case/work coordinator and AppNavigationTest checks
  guard scheduling/preflight/lifecycle regressions. Real model quality runs are unnecessary for this
  operation/UI contract; final model/physical gates remain. No model downloads/default real inference.
- `git diff --check`; schema/pin/dependency/manifest/init guards and feature imports of ai/data absent.
  No broad fault-injection campaign or redundant post-change assembly outside this scope.

## Evidence To Capture And Validator Checklist

Record base+working-tree state, canonical app/src fingerprint, raw commands/log/XML/counts/skips,
actual assigned emulator/Android identity, intentional reference review and preserved raw stage/DB
assertions. Logs never include note bodies/titles/questions. Record unresolved successor limits.

- [ ] Live model/index state is truthful; setup prerequisites do not create an index/readiness cycle.
- [ ] Reindex actually runs both stages, serializes competing indexing and reports finite real outcomes.
- [ ] CAS/revision/deletion safety, Cancel/finally, timestamp conditions and backup guards hold.
- [ ] Navigation/recreation preserve run; normal observation does not initialize native models.
- [ ] Model-free persistence/E2E checks and accessible screenshots are fresh and convincing.
- [ ] No deferred save/provenance, advanced diagnostics or semantic acceptance changes entered scope.
- [ ] Recovery successor remains intact; no false restart-resume/full-library-ready claims.
- [ ] Docs/feature evidence accurate; implementer did not accept/commit/push its own work.
