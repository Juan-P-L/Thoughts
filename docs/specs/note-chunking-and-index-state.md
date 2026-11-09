# Feature Implementation Spec: Chunk notes and track index state

## Source Feature

- `id`: `note-chunking-and-index-state`
- `area`: `indexing`
- `depends_on`: `objectbox-domain-storage`, `note-editor-crud`
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

- `feature-spec`, `feature-implementer`, `feature-validator` — plan/implement/validate this contract.
- `testing-setup` — JVM ObjectBox suites, deterministic coroutine fakes, and instrumented regression gates.
- No indexing/database/WorkManager skill exists under `.agents/skills/`; this spec is the authoritative local contract.

## Goal

After a note is saved or edited, the app produces deterministic retrieval chunks with paragraph/sentence boundaries, about 15% overlap, exact character offsets, a SHA-256 content hash, and a chunking version. The persisted index state moves through an honest chunk-only lifecycle, and editing a note marks it stale and schedules reindexing.

This is pure local Kotlin and ObjectBox work: no LLM, MediaPipe, embeddings, model pack, network, or UI change.

## Non-Goals

- Computing embeddings, loading models, HNSW queries, lexical scoring, BM25 metadata, or retrieval.
- Marking a note `INDEXED` before embeddings and lexical metadata exist.
- WorkManager workers, Hilt-Worker wiring, background constraints, or an app-start recovery sweep.
- UI rendering of index state, Settings diagnostics, progress, retry, or a reindex action.
- Changing the backup format, reindexing imports, or modifying `feature_list.json`.
- Changing the ObjectBox schema or `app/objectbox-models/default.json`.

## Job Story

When I save or edit a note, I want its text broken into stable, overlapping retrieval chunks and its index state tracked honestly, so later on-device retrieval and AI preparation can consume current chunks without pretending embeddings already exist.

## Users And Permissions

- The local device user: saving/editing a note produces chunks. No account, permission, network, or external service is involved.

## Semantic Conflict Resolution

`docs/domain-model.md` defines `INDEXED` as "chunks, embeddings, and lexical metadata are current", while this feature's verification says the state moves `stale -> indexing -> indexed`. This slice resolves the conflict by adding a distinct chunk-only state instead of weakening `INDEXED`:

| State | Meaning after this feature | Written by |
| --- | --- | --- |
| `NOT_INDEXED` | No current chunks; blank body, new note, or imported note. | Editor, import, chunker for blank bodies |
| `STALE` | Note content changed; chunks may be old. | Editor save |
| `INDEXING` | An indexing pass is in progress (chunk stage now, embedding stage later). | Chunker / embedding pipeline |
| `CHUNKED` | Chunks, offsets, hashes, and chunking version are current; embeddings and lexical metadata are **not** built. | This feature |
| `INDEXED` | Chunks, embeddings, and lexical metadata are current. | `embedding-pipeline` only |
| `FAILED` | The last indexing attempt failed; retry is available later. | This feature on failure |

The feature-list phrase "index state moves from stale to indexing to indexed" is satisfied at the chunk stage by `STALE -> INDEXING -> CHUNKED`; the literal `INDEXED` transition is deliberately deferred and must not be claimed by this feature. `CHUNKED` notes are not ready for Ask AI.

## Acceptance Scenarios

### Scenario 1: A non-blank save is chunked

Given an active note with a non-blank body whose content was just saved as `STALE`
When the reindex scheduler runs
Then the note is written as `INDEXING`, chunks are stored, the note becomes `CHUNKED`, and `INDEXED` is never written.

### Scenario 2: Chunk boundaries, overlap, offsets, and hashes

Given a note with several paragraphs, a paragraph longer than 250 words, and a short final paragraph
When the note is chunked
Then chunks are ordered by 0-based `ordinal`, each chunk is at most 250 words (target 150-250), long paragraphs split at sentence then word boundaries, adjacent chunks overlap by approximately 15% of the previous chunk's words, and for every chunk `bodyMarkdown.substring(startOffset, endOffset) == text` with a lowercase hex SHA-256 of the chunk text.

### Scenario 3: Editing marks stale and schedules reindexing

Given a note previously in `CHUNKED`
When the user changes its title or body and the debounced save completes
Then the editor persists `STALE` (or `NOT_INDEXED` for a blank body) exactly as today and calls the reindex scheduler once for that note.

### Scenario 4: Blank or whitespace-only body clears chunks

Given a note with existing chunks
When the user clears its body and saves
Then the note is `NOT_INDEXED`, its chunks and their embeddings are removed, and no empty chunk is stored.

### Scenario 5: Reindex replaces chunks atomically

Given a note with old chunks and embeddings
When a reindex pass succeeds
Then the old chunks and embeddings are removed and replaced as one reusable repository operation, never mixing old and new chunk sets.

### Scenario 6: An edit during indexing wins

Given an indexing pass has read a note snapshot
When the user saves a different body before the pass completes
Then the pass does not mark the note `CHUNKED`; the note remains `STALE` and the editor-scheduled pass handles the new body.

### Scenario 7: Failure is visible, not silent

Given the chunk write throws
When the pass handles the failure
Then the note becomes `FAILED` (if its body is still current) and the app remains usable; automatic retry is out of scope.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md` (Session 022 Transform-first decision), `feature_list.json`, `CONTEXT.md`, `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`.
- `app/src/main/kotlin/com/thoughts/app/domain/model/Note.kt` — `IndexState` enum and `Note.indexState`.
- `app/src/main/kotlin/com/thoughts/app/domain/model/Chunk.kt` — existing fields already match this slice.
- `app/src/main/kotlin/com/thoughts/app/domain/model/IndexManifest.kt` — `chunkingVersion`, pending embedding/lexical/HNSW versions, timestamps.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/{NoteRepository,ChunkRepository,IndexManifestRepository}.kt` — existing suspend CRUD surfaces.
- `app/src/main/kotlin/com/thoughts/app/data/repository/{NoteRepositoryImpl,ChunkRepositoryImpl,IndexManifestRepositoryImpl,ObjectBoxRepository}.kt` — atomic write and revision-invalidation patterns.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/{NoteEntity,ChunkEntity,IndexManifestEntity}.kt` and mappers — enums stored as strings; no schema change is needed for a new enum value.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorViewModel.kt` — save marks non-blank bodies `STALE`, blank bodies `NOT_INDEXED`.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesEntryPoint.kt` and `app/src/main/kotlin/com/thoughts/app/Navigation.kt` — Hilt entry point and ViewModel factory wiring.
- `app/src/main/kotlin/com/thoughts/app/ThoughtsApplication.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml` — WorkManager 2.12.0 is a dependency but no worker, Hilt-Worker factory, or WorkManager initialization is configured.
- `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt`, `ChunkEmbeddingRepositoryTest.kt`; `feature/notes/FakeNoteRepository.kt`, `NoteEditorViewModelTest.kt` — real-store JVM tests and deterministic ViewModel fakes.
- `DESIGN.md` — the editor status row reserves index state, but no UI is in this slice.

### Existing Patterns To Follow

- Domain stays pure Kotlin; ObjectBox, Hilt, and Android types stay out of `domain`.
- Repository writes run on the injected IO dispatcher; multi-row writes use `store.callInTx`.
- `NoteRepositoryImpl` is the only note writer and bumps its revision counter after successful writes; the indexer must write through it, not directly to `NoteEntity`.
- `ChunkRepository.replaceForNote` already deletes the note's old chunks and embeddings inside one transaction.
- Unit tests use `runTest`, `MainDispatcherRule`, and fakes; ObjectBox suites use a temporary store and `Dispatchers.Unconfined`.
- Gradle commands go through `bash scripts/gw.sh` with redirected logs and a 600 s timeout.

### Current Gaps

- No chunker, index use case, scheduler, or `CHUNKED` state exists. No source writes `IndexState.INDEXING` or `INDEXED` today.
- `NoteRepository` has no atomic compare-and-set for index-state writes, so a second writer could overwrite a newer editor save.
- WorkManager is declared but unused; there is no `androidx.hilt:hilt-work` dependency, `HiltWorkerFactory`, or worker.
- The manifest has no explicit "embeddings pending" marker; an empty `embeddingModelId` and `lexicalScorerVersion = 0` are used for that purpose.
- The planner did not rerun Gradle; baseline evidence is Session 022 (`./init.sh` passed on 2026-11-09). The implementer must rerun it.

## Technical Approach

### State model

- Add `IndexState.CHUNKED` (chunk-ready, embeddings pending). Update `Note.kt` KDoc; `NoteEntity.indexState` is already a string so **no ObjectBox schema or `default.json` change** occurs.
- Keep the editor contract: non-blank save -> `STALE`, blank save -> `NOT_INDEXED`.
- Add `NoteRepository.setIndexStateIfBodyUnchanged(id, expectedBodyMarkdown, state): Note?`. It runs in one transaction, only for an active note, only when the current body matches, and never changes content or `updatedAt`. It bumps the existing revision counter. Returning `null` means missing/deleted/changed.
- `INDEXED` must have no writer in this slice. `CHUNKED` is the terminal state until `embedding-pipeline` adds embeddings and lexical metadata.

### Chunking rules

- `NoteChunker` is deterministic, pure Kotlin, and versioned with `CHUNKER_VERSION = 1`; the same value is written to `Chunk.indexVersion` and `IndexManifest.chunkingVersion`.
- Work on the original `bodyMarkdown`; do not strip Markdown or normalize text, so offsets remain exact UTF-16 indices (`substring(startOffset, endOffset) == text`).
- Trim leading/trailing whitespace from each chunk; chunks may skip whitespace gaps and may overlap.
- Paragraph boundary = blank line or whitespace-only line. Paragraphs over 250 words split after `.`/`!`/`?` followed by whitespace, or at a newline. A single sentence still over 250 words splits at the last whitespace before the cap; no-whitespace input stays one chunk.
- Greedily pack each chunk (including any overlap prefix) into 150-250 words: close before a unit would exceed 250, and prefer closing at or above 150. The last chunk may be shorter.
- Overlap about 15%: start the next chunk at a trailing unit boundary closest to 15% of the previous chunk's word count; if no whole unit fits, snap backwards to a word boundary inside the previous tail. Never take 100% of the previous chunk and always start after its start. Tests accept roughly 10-20%.
- `contentHash` = lowercase hex SHA-256 of the chunk text in UTF-8. `ordinal` starts at 0 and increases by 1. Empty/whitespace bodies produce zero chunks.
- The 512-token EmbeddingGemma limit is enforced by `embedding-pipeline`, not by token-counting here.

### Indexing use case and trigger

- `IndexNoteUseCase` (in `ai/indexing`) does: load note (missing/deleted -> no-op); blank -> delete chunks via the repository, set `NOT_INDEXED` with the CAS method, done; non-blank -> CAS to `INDEXING`; chunk the snapshot; check the body is still current; `ChunkRepository.replaceForNote`; CAS to `CHUNKED`; upsert the manifest; return a small result. Catch failures, CAS to `FAILED` when the body is still current, and never throw into the app scope.
- Manifest write preserves an existing row's `embeddingModelId`, `lexicalScorerVersion`, `hnswIndexVersion`, and `lastFullIndexAt`; defaults are `""`, `0`, `0`, and `null`. It sets `chunkingVersion = 1` and `lastIndexedNoteAt = clock()` (last successful chunk write; the embedding stage overwrites it per note). `embeddingModelId = ""` and `lexicalScorerVersion = 0` explicitly mean "not built yet".
- Trigger: an in-process `ReindexScheduler` port in `domain/index`, implemented in `ai/indexing` on an application-lifetime coroutine scope. The editor calls `schedule(noteId)` after a successful content save (both `STALE` and blank `NOT_INDEXED`); a no-op flush or failed save does not schedule. The implementation serializes passes app-wide and coalesces duplicate per-note requests so only one pass runs at a time and two passes never interleave. Tests inject `FakeReindexScheduler`; production is not started in unit tests.
- Why not WorkManager now: chunking is cheap, bounded, model-free, network-free text processing; deterministic in-process passes keep save-to-chunk behavior and tests simple. `embedding-pipeline` owns WorkManager because model loading, constraints, retries, and cancellation are required there. `ReindexScheduler` is the seam: that feature can either enqueue a combined worker or keep chunking in-process and enqueue the embedding pass after `CHUNKED`.
- Later impact: `embedding-pipeline` must consume `CHUNKED` notes, set `INDEXING`, compute embeddings (and lexical metadata when that feature exists), then set `INDEXED`; Ask readiness/retrieval must exclude `CHUNKED`. A chunking-version change forces a full rebuild there; this slice only writes version 1.
- Lexical metadata is deliberately out: no tokens, stopwords, BM25 fields, or new entity. `lexical-scorer` computes scores later; the title plus `Chunk.text` are already available.
- Residual risk: a process kill between the `INDEXING` and `CHUNKED` writes can leave a note `INDEXING`, and a kill before the in-process pass leaves it `STALE`; there is no startup sweep until `index-rebuild-and-resilience`. The next edit re-schedules. Record this in risks.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/model/Note.kt` — add `CHUNKED` and refresh the state KDoc.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/NoteRepository.kt` — add the CAS index-state method.
- `app/src/main/kotlin/com/thoughts/app/data/repository/NoteRepositoryImpl.kt` — implement the CAS transaction and invalidation.
- `app/src/main/kotlin/com/thoughts/app/domain/index/ReindexScheduler.kt` — create the scheduling port.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/NoteChunker.kt` — create the pure chunker and constants.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/IndexNoteUseCase.kt` — create state/chunk/manifest orchestration.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/InProcessReindexScheduler.kt` — create the serialized coalescing implementation.
- `app/src/main/kotlin/com/thoughts/app/ai/di/IndexingModule.kt` — create Hilt providers for the app scope, chunker, use case, and scheduler.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteEditorViewModel.kt` — inject the scheduler and schedule after a successful changed save.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesEntryPoint.kt` — expose the scheduler.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` — pass the scheduler into `NoteEditorViewModel.Factory`.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/NoteChunkerTest.kt` — create paragraph/sentence/overlap/offset/hash/determinism tests.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/IndexNoteUseCaseTest.kt` — create transition, blank, failure, superseded, manifest, and replacement tests with fakes.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/InProcessReindexSchedulerTest.kt` — create coalescing/serialization tests on a `TestScope`.
- `app/src/test/kotlin/com/thoughts/app/data/NoteRepositoryIndexStateTest.kt` — create the real-ObjectBox CAS test.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/{NoteEditorViewModelTest,FakeNoteRepository}.kt` and a `FakeReindexScheduler.kt` — scheduling assertions and the new fake method.
- Do not modify `app/objectbox-models/default.json`, permissions, dependencies, model files, or existing screens.

## Visual Design Impact

- UI involved: no; design source and new artifacts are not applicable.
- Screens or states affected: none rendered. `NoteRepository.observeActive()` already exposes `Note.indexState`; the editor status row can render it later. Showing `CHUNKED` as user-facing "Indexed" would be false, so this slice adds no label.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — `domain/index` port + `ai/indexing` implementation, CAS second-writer rule, chunking/state semantics, manifest pending markers, in-process scheduling and the WorkManager seam.
- `docs/domain-model.md`: update — add `CHUNKED`, clarify `INDEXING`/`INDEXED`, chunking rules, transitions, manifest pending fields, and the editor/import behavior.
- `CONTEXT.md`: update — add `chunked` to the Index State glossary.
- `docs/technical-discovery.md`: update — concrete chunking parameters, hash/offset invariants, and why chunking is in-process while embedding uses WorkManager.
- `docs/risks-and-open-questions.md`: update — resolve the chunking-policy question; record the interrupted-`INDEXING`/`STALE` no-sweep risk and the second-writer CAS mitigation.
- `CONSTRAINTS.md`: not needed — the file does not exist and no new repo-wide MUST/MUST NOT is introduced.
- `AGENTS.md`: not needed — workflow, startup, and verification rules do not change.
- `DESIGN.md`: not needed — no UI change.

## Implementation Plan

1. Add `CHUNKED` and the atomic CAS note-state method, with the real-store test.
2. Implement and unit-test `NoteChunker` against the specified boundaries, overlap, offsets, and hashes.
3. Implement `IndexNoteUseCase`, manifest updates, blank/failure/superseded handling, and fake-based tests.
4. Implement `InProcessReindexScheduler`, wire Hilt and the editor save path, and add scheduling tests.
5. Run the full verification chain, update durable docs, and record evidence in `feature_list.json`/`PROGRESS.md`.

## Implementation Tasks

- [x] Add `IndexState.CHUNKED` and update its KDoc without changing the ObjectBox schema.
- [x] Add and implement `setIndexStateIfBodyUnchanged` with an ObjectBox transaction test.
- [x] Implement `NoteChunker` with `CHUNKER_VERSION` and add all pure unit tests.
- [x] Implement `IndexNoteUseCase` with `STALE -> INDEXING -> CHUNKED`, blank clearing, failure, superseded, replacement, and manifest tests.
- [x] Implement `InProcessReindexScheduler` and test per-note coalescing and app-wide serialization.
- [x] Wire the scheduler through `ai/di`, `NotesEntryPoint`, `Navigation`, and `NoteEditorViewModel`; add save/no-op/failure scheduling tests.
- [x] Verify `INDEXED` has no production writer and `app/objectbox-models/default.json` is unchanged.
- [x] Update the five durable docs listed above.
- [x] Record baseline/unit/connected evidence and set the feature to `passing` (not `accepted`).

## Verification Plan

- `./init.sh` — non-blocking gate; expected `Baseline verification passed.` and `BUILD SUCCESSFUL`. It must not start WorkManager, a worker, or any long-running process.
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` — all existing suites plus the new chunker/use-case/scheduler/CAS/ViewModel suites pass; no device or real model is needed.
- `bash scripts/gw.sh :app:connectedDebugAndroidTest` — existing 19 tests stay green on the Gradle-detected API 37 device; proves the new Hilt graph and editor scheduling do not break app startup or editor flows. No new instrumented test is required because no UI or observable flow changed; JVM coverage is deterministic.
- `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` — remains green with unchanged references; no new reference is expected.
- `git diff --exit-code -- app/objectbox-models/default.json` — schema baseline unchanged.
- `rg "IndexState\.INDEXED" app/src/main` — no production writer; only tests/fixtures may reference it.
- `git diff --check` — whitespace clean.

## Evidence To Capture

- Baseline output and exit code.
- Unit suite counts and names, explicitly listing `NoteChunkerTest`, `IndexNoteUseCaseTest`, `InProcessReindexSchedulerTest`, `NoteRepositoryIndexStateTest`, and the new `NoteEditorViewModelTest` scheduling cases.
- Assertions that transitions were `STALE -> INDEXING -> CHUNKED`, `INDEXED` was never written, blank bodies produced no chunks, and offsets/hashes matched exactly.
- Connected suite count/failures and the device/API used.
- Screenshot suite result and confirmation that no reference changed.
- `default.json` unchanged; no new dependency, permission, network, model-pack, MediaPipe, or LLM code.
- Durable docs updated and residual risks recorded.

## Validator Checklist

- [ ] `CHUNKED` is a distinct state; this slice never writes `INDEXED`; `INDEXED` still means chunks + embeddings + lexical metadata current.
- [ ] Editor saves still write `STALE` for non-blank bodies and `NOT_INDEXED` for blank bodies; scheduling happens once after a successful changed save and not on no-op/failed saves.
- [ ] Chunking is deterministic, paragraph/sentence-aware, 150-250 words with about 15% overlap, exact UTF-16 offsets, SHA-256 hashes, ordinals from 0, and `indexVersion = 1`.
- [ ] Blank/whitespace bodies produce no chunks and clear old chunks/embeddings.
- [ ] State writes use the atomic body-guarded CAS; an edit during indexing leaves the note `STALE`; the indexer writes only through repositories.
- [ ] The manifest records `chunkingVersion = 1` and `lastIndexedNoteAt`, preserves pending embedding/lexical/HNSW markers, and no lexical metadata is invented.
- [ ] Reindex scheduling is deterministic and testable with fakes; no WorkManager, long-running process, real model, MediaPipe, LLM, embedding, or network is used.
- [ ] No ObjectBox schema/`default.json` change, dependency change, permission change, or UI/screenshot change was added.
- [ ] The five durable docs and `feature_list.json`/`PROGRESS.md` evidence are updated; status is `passing`, not `accepted`.
- [ ] Residual risks (interrupted `INDEXING`/`STALE` without a startup sweep; later embedding-pipeline consumption of `CHUNKED`) are documented.
