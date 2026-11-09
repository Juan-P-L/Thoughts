# Validation: note-chunking-and-index-state

- Feature id: `note-chunking-and-index-state`
- Worktree / branch: `ce5f59/hidden-knight` / uncommitted working tree
- Base commit: `d271cff` (`main` tip)
- Spec: `docs/specs/note-chunking-and-index-state.md`
- Validated on: 2026-11-09 (independent feature-validator subagent)
- Verdict: **accept**

## Skills loaded

The validator loaded and applied the `feature-validator` skill with its `references/validation-rubric.md` and
`references/security-checklist.md`. The spec names `feature-spec`, `feature-implementer`, `feature-validator`
and `testing-setup`; no indexing-specific skill exists under `.agents/skills/`.

## Scope assessment

In scope and implemented: `IndexState.CHUNKED` as a distinct chunk-only state; the pure deterministic
`NoteChunker` (paragraph/sentence/word units, 250-word cap, ~15% overlap, exact UTF-16 offsets, lowercase
SHA-256, 0-based ordinals, `CHUNKER_VERSION`/`indexVersion = 1`); `IndexNoteUseCase`
(`STALE -> INDEXING -> CHUNKED`, blank-body clearing, atomic `replaceForNote`, body-guarded supersession,
`FAILED` only while the body is current, manifest upsert preserving pending embedding/lexical/HNSW markers);
the atomic `NoteRepository.setIndexStateIfBodyUnchanged` CAS; the `domain/index` scheduling port and the
serialized coalescing `InProcessReindexScheduler`; Hilt/editor wiring so a successful changed save schedules
exactly once; and the five required durable-doc updates.

Out of scope and correctly absent: no `IndexState.INDEXED` writer, embeddings, lexical metadata/BM25, HNSW,
retrieval, WorkManager/worker/Hilt-Worker, app-start sweep, model pack, MediaPipe, LLM, network, UI, settings,
backup-format, dependency, permission, or ObjectBox schema change.

The uncommitted diff also carries Session 022 harness edits to `feature_list.json` (dependency re-scoping and
notes) and `PROGRESS.md` (Session 022 log) that pre-date this feature. They are not this feature's work; noted
so the orchestrator's feature commit/message accounts for them.

## Verification actually run

All Gradle calls were made from Git Bash (`C:\Program Files\Git\bin\bash.exe`) through `scripts/gw.sh` with
output redirected to log files and an explicit 600 s timeout. Device-backed tests were **not** rerun: the
recorded connected XML is newer than the last source edit and no source changed after it.

| Command / check | Result | Evidence |
| --- | --- | --- |
| `./init.sh` (validator rerun) | exit 0 | `BUILD SUCCESSFUL in 17s`, 44 tasks, `Baseline verification passed.` |
| `bash scripts/gw.sh :app:testDebugUnitTest --rerun` (validator rerun) | BUILD SUCCESSFUL in 20s | 21 suites / 146 tests / 0 failures / 0 errors; fresh XML written 20:28 |
| `git diff --check` | exit 0 | clean |
| `git diff --exit-code -- app/objectbox-models/default.json` | exit 0 | schema unchanged |
| `git grep -n 'IndexState\.INDEXED' -- app/src/main/kotlin` | no matches (exit 1) | `INDEXED` has no production writer |
| `git status --porcelain -- app/objectbox-models app/build.gradle.kts gradle/libs.versions.toml app/src/main/AndroidManifest.xml app/src/screenshotTestDefaultDebug` | no entries | no schema/dependency/permission/screenshot-reference change |
| Connected XML inspection (`app/build/outputs/androidTest-results/connected/debug/`) | 19 tests / 0 failures / 0 errors | `AppNavigationTest` 8, `HomeSearchTest` 3, `NoteEditorCrudTest` 3, `TagManagementTest` 5; `device=emulator-5554`; XML written 20:23, after the last source edit 20:18:57 |
| Screenshot report inspection (`app/build/reports/tests/testDebugScreenshotTestDefaultTestSuite`) | 19 / 19 passed, 0 failed | no `diff` directories, no reference-image changes in `git status`; report written 20:24 |
| `feature_list.json` parse | valid | 27 features; this feature `passing` with 3 evidence entries |
| Code review | pass | new `ai/indexing`, `ai/di`, `domain/index`, CAS, editor path, tests, docs read line by line |

Unit suites of interest from the rerun: `NoteChunkerTest` 9, `IndexNoteUseCaseTest` 9,
`InProcessReindexSchedulerTest` 5, `NoteRepositoryIndexStateTest` 4, `NoteEditorViewModelTest` 19 (including the
4 new scheduling cases).

Not rerun, with reason: `:app:connectedDebugAndroidTest` (fresh XML inspected; avoids serializing against other
device-backed sessions) and `:app:testDebugScreenshotTestDefaultTestSuite` (fresh report inspected; references
unchanged and no UI in the diff).

## Spec conformance

| Validator checklist item | Result |
| --- | --- |
| `CHUNKED` distinct; never writes `INDEXED`; `INDEXED` still means chunks + embeddings + lexical metadata | pass - `Note.kt` state order and KDoc, no `IndexState.INDEXED` in `app/src/main`, docs keep the stricter meaning |
| Editor saves write `STALE`/`NOT_INDEXED`; scheduling once after a successful changed save, not on no-op/failed saves | pass - `saveNow` returns before `update` on unchanged text; schedules only after `repository.update` succeeds; four new ViewModel tests |
| Deterministic chunking, paragraph/sentence-aware, 150-250 words, ~15% overlap, exact UTF-16 offsets, SHA-256, 0-based ordinals, `indexVersion = 1` | pass - chunker is clock/RNG-free; tests assert `substring` offsets, lowercase hashes, ordinals, 250-word cap, 10-20% overlap, determinism |
| Blank/whitespace bodies produce no chunks and clear old chunks/embeddings | pass - empty chunk list; `clearChunks` calls `deleteForNote` (chunks + embeddings in one transaction) then CAS to `NOT_INDEXED` |
| Atomic body-guarded CAS; an edit during indexing leaves the note `STALE`; indexer writes only through repositories | pass - read-check-write inside `store.callInTx`, active-only, no content/`updatedAt` mutation, `invalidate()`; real-store test covers match/mismatch/missing/deleted/edit-during-indexing; no `NoteEntity` use in `ai/` or `domain/` |
| Manifest records `chunkingVersion = 1` and `lastIndexedNoteAt`, preserves pending markers, invents no lexical metadata | pass - copies existing `embeddingModelId`/`lexicalScorerVersion`/`hnswIndexVersion`/`lastFullIndexAt`; empty-string and zero defaults mean not built yet; tested both ways |
| Deterministic, fake-testable scheduling; no WorkManager/model/MediaPipe/LLM/embedding/network | pass - `InProcessReindexScheduler` on an injected scope, `FakeReindexScheduler` in editor tests; no such imports in the diff |
| No ObjectBox schema/dependency/permission/UI/screenshot change | pass - verified by diff and status above |
| Durable docs and harness evidence updated; status `passing`, not `accepted` | pass - the five docs, `feature_list.json` (3 evidence entries) and `PROGRESS.md` Session 023 are updated; status is `passing` |
| Residual risks documented | pass - interrupted `INDEXING`/`STALE` without a startup sweep, and `embedding-pipeline` consuming `CHUNKED`, are in `docs/risks-and-open-questions.md` and Session 023 |

Acceptance scenarios 1-7 are each backed by a named test or real-store check as claimed. The literal
`STALE -> INDEXING -> INDEXED` feature-list phrase is deliberately satisfied at the chunk stage as
`STALE -> INDEXING -> CHUNKED`, per the spec semantic-conflict section, and the evidence records that.

## Findings by severity

No Critical, High, or acceptance-blocking Medium findings.

Non-blocking Low notes:

1. The spec `## Implementation Tasks` checkboxes are still unchecked; other completed specs tick them.
   Optional doc cleanup.
2. `feature_list.json` `user_visible_behavior` still says the save produces lexical metadata and exposes the
   note index state. This slice deliberately defers lexical metadata and adds no UI. The evidence and `notes`
   field make the deferral explicit, so this is wording, not behavior.
3. `NoteRepositoryIndexStateTest` proves the CAS writes and survives a reopen but does not assert an
   `observeActive()` emission. The implementation calls `invalidate()` on success and the observation surface
   is covered by `NoteRepositoryObservationTest`; an explicit emission assertion would close that gap.
4. For uneven paragraph sizes an interior chunk can close below the 150-word target (a 120-word paragraph
   followed by a long unit), and the overlap ratio is only held to ~10-20% for chunks longer than a few words.
   This matches the spec target/prefer language and the hard 250-word cap; tests assert the cap and overlap on
   realistic input.
5. The connected XML records `device = emulator-5554` but not the API level, so API 37 is not independently
   re-derivable from the artifact. It does not affect the pass result.
6. The feature commit will also include pre-existing Session 022 edits in `feature_list.json`/`PROGRESS.md`;
   harmless, but the commit message should not imply they are chunking work.

## Security assessment

Feature-scoped review per `references/security-checklist.md`: no blocking or notable findings. The slice is
pure local Kotlin + ObjectBox. There is no network, AI runtime, model loading, account, secret, file I/O, new
dependency, or new permission. Note text is parsed in memory and written through existing repositories;
`startOffset`/`endOffset` are indices into the input string the app already owns (`String.substring` bounds
are guaranteed by the word spans), SHA-256 is computed locally, and no content is logged, echoed to a template,
or used in a query string. External backup remains out of scope and unchanged.

## Documentation / harness assessment

The five durable docs describe chunk units, cap/overlap, offset/hash invariants, the chunk-stage state machine,
the second-writer CAS rule, manifest pending markers, in-process scheduling, and the WorkManager seam
consistently with the code. `AGENTS.md`, `CONSTRAINTS.md` (absent) and `DESIGN.md` correctly stay unchanged.
`init.sh` still runs the non-blocking `gradlew --version` + `assembleDebug` gate and passes. `feature_list.json`
and `PROGRESS.md` reflect `passing` (not `accepted`), the deferred `INDEXED` transition, the residual risks and
the next best step (independent validation, then orchestrator acceptance/commit).

## Required follow-up

- Orchestrator: persist `accepted`, mention the deferred `INDEXED`/lexical-metadata scope (and the carried
  Session 022 harness edits) in the feature commit, and leave `embedding-pipeline` as the owner of `INDEXED`.
- Optional cleanup only: tick the spec implementation tasks and consider tightening the feature-list
  `user_visible_behavior` wording.
