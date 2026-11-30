# Feature Implementation Spec: Index rebuild and resilience

## Source Feature

- `id`: `index-rebuild-and-resilience`; area: quality; status at planning: `not_started`.
- Dependencies: accepted `embedding-pipeline`, `ai-settings-and-diagnostics`.
- Source: `feature_list.json`; base `5d3d4e8706cffd80e11a9099538599094a0b2771`; issue #46.

## Goal

Recover disposable index data and model readiness after interruptions or local failures while preserving notes. Extend existing Settings Reindex with restart recovery; do not reduce this to manual-only repair.

## Non-Goals

- Repairing a structurally unreadable ObjectBox database that also holds primary notes, arbitrary filesystem corruption, or hardware failure.
- New model choices, model quality qualification, cloud fallback, advanced diagnostics or stress campaigns.
- Background generation, persisting drafts, changing backup format, or resuming cancelled AI output.
- A promise that storage-full writes succeed; errors must remain contained and recovery must work once space is available.

## Job Story / Users And Permissions

When indexing or a download is interrupted, I want my notes to remain usable and AI to recover or tell me how to retry. The sole device owner uses existing Notes, Settings and AI setup actions; no new permissions or accounts.

## Relevant Skills

- `.agents/skills/android-cli/SKILL.md`: inventory/select one device and inspect recovery UI for focused verification.
- Role skills: planner `feature-spec`, implementer `feature-implementer`, validator `feature-validator`.
- No native inference API changes are planned; LiteRT runtime skills are not needed for scheduler/repository recovery.

## Acceptance Scenarios

### 1. Interrupted automatic indexing and imports

Given active nonblank notes persisted as `NOT_INDEXED`, `STALE`, `INDEXING`, `CHUNKED` or `FAILED`, including imported notes,
when the process starts again (and when an import completes),
then a bounded asynchronous recovery sweep schedules/rebuilds all eligible notes without editing them, including a library larger than the old 50-note backlog limit.
Completed valid notes are retained; blank/deleted notes do not run inference. One failed note does not prevent later notes. No endless retry loop occurs under persistent failure.

### 2. Explicit rebuild survives interruption

Given an explicit Settings rebuild interrupted after some notes finish,
when a new process starts,
then durable note state/checkpoint is enough to resume unfinished repair and expose meaningful progress or recovered idle status, without falsely publishing full completion.
A fresh explicit Reindex remains available. Cancel is terminal for that explicit run; it must not silently restart the cancelled full run. Later normal recovery may repair unfinished stale notes.

### 3. Missing, corrupt and outdated model packs

Given a row marked installed but a missing, wrong-size or same-size wrong-checksum final file,
when startup verification runs,
then local-only validation marks the pack unusable, readiness shows setup/re-download, and notes stay usable.
Verification must run off the main thread, serialize with downloads, respect cancellation and never download automatically. An absent pack never downloaded is not gratuitously reported corrupt.
A later explicit valid download/restoration allows indexing/readiness to recover. Check metadata against the compiled pin, not just a nonblank model identifier.

### 4. Index damage and version drift

Given current primary notes but missing/inconsistent chunks or vectors, or obsolete chunker/model/HNSW version markers,
when startup recovery or explicit Reindex executes,
then disposable data is rebuilt from current note revisions, compatible markers are published by successful real stages, and stale derived data is not advertised as a current complete index.
No destructive wipe of the notes database. Unsupported physical HNSW/database corruption is explicitly distinguished from derived-row/version damage.

### 5. Storage failure then recovery

Given injected ENOSPC/IO failures during model install, chunk replacement, vector/manifest persistence or checkpoint write,
when the operation fails,
then errors stay contained, primary note contents/timestamps/tags/provenance survive, no false `INDEXED` or successful full timestamp is recorded, and Settings/setup provides retry or reindex.
When the failure is removed, a retry/new startup recovers the same notes. Best-effort failure-state writes may also fail: contain that secondary exception too.

### 6. Concurrent work and usability

Given recovery overlaps an edit, import, automatic worker or explicit rebuild,
when stages execute,
then the shared `IndexStageRunner` serializes mutations; stale revisions never win; import uses existing exclusion policy; cancelled/superseded work cannot report completion.
Notes CRUD/search remain reachable while recovery runs, with no main-thread disk/hash/native work and zero recovery-owned network calls.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, discovery/domain/risk/technical docs, `DESIGN.md`.
- `ThoughtsApplication.kt`: currently only Hilt application, no recovery initialization.
- `ai/indexing/IndexNoteUseCase.kt`, `EmbedNoteUseCase.kt`: guarded note state, chunk/embedding stages; some state writes occur outside try or can fail inside catch.
- `ai/indexing/InProcessReindexScheduler.kt`, `IndexStageRunner.kt`, `LibraryReindexCoordinator.kt`: in-process queue; shared mutex; finite explicit full snapshot and completion/cancel admission.
- `ai/di/IndexingModule.kt`: application scope and stage/scheduler wiring.
- `ai/work/EmbeddingWorkCoordinator.kt`, `WorkManagerEmbeddingScheduler.kt`, `EmbeddingPackPreflight.kt`: durable per-note embedding; only 50 pending discovery; metadata/size check without hash.
- `ai/download/ModelPackDownloader.kt`, `FileModelPackFileStore.kt`: mutex-serialized `verifyInstalled`, streaming SHA256, partial resume, download verification already implemented.
- `data/repository/ChunkRepositoryImpl.kt`: atomic per-note replacement removes old embeddings.
- `domain/repository/EmbeddingRepository.kt`, `domain/setup/AiReadiness.kt`: vector lookup and currently permissive manifest-based readiness.
- `domain/index/LibraryReindexer.kt`, `feature/settings/IndexSettingsViewModel.kt`: existing progress/retry surface and active counts.
- Relevant tests discovered: `LibraryReindexCoordinatorTest`, `LibraryReindexPersistenceTest`, `IndexNoteUseCaseTest`, `ModelPackDownloaderTest`, `IndexSettingsTest`.

### Existing Patterns / Gaps

Use current repository ports, Hilt scope, pin manifest and typed outcomes. Preserve Settings cancellation finalization repair. Startup sweep, import trigger, current-data audit and persistent full-run intent are absent. Download hashing exists but has no startup caller. Readiness currently treats any nonblank embedding marker and positive HNSW version as usable. The spec must close these gaps without duplicating all indexing logic.

## Technical Approach

1. Add an application-owned recovery coordinator/entry seam, started once asynchronously at application startup. Inject lazily if needed so startup work cannot initialize native models or block `onCreate`. It must contain failures and be testable without Android/model binaries.
2. Audit installed packs through existing offline `verifyInstalled`; use the downloader mutex rather than an independent filesystem race. Run IO/hash work on IO dispatcher. Keep never-installed/partial rows and download resume semantics intact. Avoid repeating multi-GB hashing per note.
3. Audit note-derived data under shared stage ownership: current versions, expected chunk identity/hash/ordinal, required finite vector dimensions and coverage. Reuse deterministic chunker/repositories; repair inconsistent indexed notes. Process finite snapshots in batches without silently truncating at 50; stop/retry policy must be bounded.
4. Persist full-rebuild intent/checkpoint before changing notes (one small app-private record/DataStore or equivalent; no second product entity necessary). Resume unfinished work after process restart, clear only on true completion or explicit cancel, and retain existing snapshot/revision and full timestamp safeguards. Reprocessing an uncertain note is acceptable; duplicate notes are not.
5. Ensure import-completion and embedding-install events can trigger pending recovery, without requiring another edit or reopening the app. Respect backup/reindex exclusion and unique scheduling ownership. Startup work should reuse existing chunk/embed stages, not invent parallel state writers.
6. Harden state-write error containment around first state transitions and best-effort failure writes. Failed writes must not escape into Application/UI or strand coordinator ownership. Atomic chunk replacement and guarded completion remain mandatory.
7. Existing Settings/setup states supply progress, cancel, retry and setup routes. Add only minimal localized explanatory text/state if existing UI cannot communicate recovered failure. Preserve ordinary notes and existing navigation.

## Expected File Changes

- `ThoughtsApplication.kt`, `ai/di/IndexingModule.kt`, new `ai/indexing/*Recovery*.kt` and small checkpoint adapter: startup orchestration and durable resume.
- `ai/indexing/LibraryReindexCoordinator.kt`, stage use cases, `ai/work/*`: shared recovery, error containment and bounded scheduling changes as needed.
- Existing import-completion wiring and embedding-install scheduler seam: recovery trigger.
- Readiness/index validation/preflight and repositories only as needed to prove current derived state.
- `feature/settings`, `ui/settings`, `values{,-es}/strings.xml`: only if actionable recovery needs copy/state additions.
- Focused JVM/ObjectBox tests and `androidTest/.../settings` or new recovery tests; small opt-in process-restart driver if necessary.
- `PROGRESS.md`, `feature_list.json`, architecture/domain/risk docs.

## Visual Design Impact

Existing Material3 Settings/setup patterns, readable failure text and retry/reindex/setup buttons. No new screen or design asset. Notes remain navigable. Screenshot comparison is required if visual output changes; regenerate only intentional changed references.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update recovery ownership, checkpoint lifetime, version/hash audit and limits.
- `docs/domain-model.md`: replace historical no-startup-sweep claims with actual state/resume/cancel/import semantics.
- `docs/risks-and-open-questions.md`, `docs/technical-discovery.md`: close only proven gaps; distinguish primary-store corruption and storage exhaustion limits.
- `AGENTS.md`, `init.sh`: no workflow change needed. `init.sh` remains non-blocking version/build gate.
- `CONSTRAINTS.md`: no new file; existing architecture owns these constraints.
- `PROGRESS.md`, selected feature evidence/status: update without altering accepted history or semantic model blockers.

## Implementation Plan / Tasks

- [x] Add deterministic recovery/audit policy and tests; identify exact checkpoint and admission ownership before wiring.
- [x] Wire asynchronous startup/import/install recovery and durable explicit-run resume.
- [x] Integrate offline installed-pack verification/current index version checks and safe derived repair.
- [x] Contain storage/state-write failures and preserve revision/cancel/finalization behavior.
- [x] Verify focused recovery persistence/process restart and Settings usability; update evidence/docs.

## Verification Plan

- Baseline already passed: `timeout 600 ./init.sh`, 31s, raw `C:/Users/JP/AppData/Local/Temp/thoughts-resilience-baseline.log`, base SHA above. Ignored local.properties copied from base checkout. Process-only existing trusted certificate store supplied through JAVA_TOOL_OPTIONS; no source/global changes.
- Run `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest :app:lintDebug > <log> 2>&1`; no redundant separate assemble when device/test tasks compile changed variant.
- Deterministic fault tests use tiny valid fixture packs/checksums and fake embedder; no real inference/download. Cover same-size corruption, missing file, successful re-download, model/version drift, missing vectors/chunks, blank/deleted notes, >50 pending notes, retry exhaustion, edit races, cancel/final timestamp and IO failure at both operation and failure-state writes.
- Real ObjectBox close/reopen integration must persist interrupted states/checkpoint and recover with a fresh coordinator and unchanged notes. This is persistence coverage; distinguish it from actual OS process-kill evidence.
- Add one focused device restart scenario using isolated fixture data and deterministic debug/test embedder: seed/persist interrupted reindex, stop process, relaunch, assert automatic recovery and readable/editable notes. Record process IDs/revision and restore fixtures; never kill the instrumentation process and then count unexecuted assertions as pass. Host two-phase orchestration is acceptable.
- Run focused instrumented recovery/Settings tests with `ANDROID_SERIAL` and matching injected serial on an inventoried exclusive device; retain raw XML/logs. Default `:app:connectedDebugAndroidTest` supports class filters. Reuse unchanged existing tests rather than rerunning whole offline/native model campaign.
- If UI output changes, run screenshot comparison (update references only intentionally). No exhaustive benchmark/stress or real-model semantic gate belongs here.

## Evidence To Capture

Source base plus final working-tree fingerprint/revision; exact commands, raw logs/XML and counts; test matrix mapped to scenarios; device/Android/serial and before/after process identity for restart; primary-data preservation and cleanup proof; observed retry bounds and current marker/timestamp behavior. Record limitations explicitly. Implementer marks `passing` only after execution, independent validator decides acceptance.

## Validator Checklist

- [ ] All six scenarios have fresh raw evidence; automatic recovery and durable explicit resume are implemented.
- [ ] No hidden 50-note truncation, infinite retry, unowned concurrent writer or cancelled full-run restart.
- [ ] Metadata/size/hash and current index version checks lead to actionable readiness; no recovery download.
- [ ] Storage failure includes secondary state/checkpoint write failures and later successful recovery.
- [ ] Notes/content/relations survive; no false success marker; shared lock and revision checks preserved.
- [ ] Focused E2E/process evidence really executes; fixture cleanup/device selection documented.
- [ ] Scope stays bounded; accepted semantic/model evidence remains unresolved; harness/docs updated.
## Implementation evidence / bounded device scenario

Self-verification and raw paths are in PROGRESS Session059. Real ObjectBox reopen covers interrupted durable full intent with a deterministic embedder, while the actual device process-kill scenario seeds INDEXING and proves Application-startup automatic chunk recovery without model provisioning. The host runner scripts/verify-index-restart.ps1 performs Settings, seed, force-stop and verify with90s per-invocation timeouts and rejects missing/unexecuted tests. This separates actual process proof from model-free persistence/full-rebuild proof. No visual UI change was needed.
### Validator version-drift repair

Before a chunk/embed stage can publish replacement global version markers, the shared stage guard durably marks every old INDEXED active note STALE. Interrupted/failed invalidation prevents the stage from running and leaves old markers for retry. Remaining STALE responsibility survives first-stage publication and process restart, including a competing worker that runs before startup's snapshot. Real ObjectBox regression cases cover interruption after first publication, a failed remaining note with later successful retry, and worker-before-startup publication.