# Validation: summarize-selection

- Feature id: `summarize-selection`
- Worktree / branch: `my_thoughts-worktrees/summarize-selection` / `feature/summarize-selection`
- Base commit: `e932aee`
- Spec: `docs/specs/summarize-selection.md`
- Validated on: 2026-11-10 (independent feature-validator subagent)
- Verdict: **accept**

## Skills loaded

The validator loaded the spec's required skills from `.agents/skills/`: `litert-lm`, `testing-setup`,
`navigation-3`, `jetpack-compose-performance` and `edge-to-edge`, together with `feature-validator`
and its rubric/security checklist.

## Scope assessment

In scope and implemented: a summarize-only Transform result session. `TransformPromptViewModel` resolves
route ids through `NoteRepository.get`, keeps active non-blank notes, fails interrupted non-terminal AI jobs,
creates one `SUMMARIZE`/`SELECTION` job (`summary-v1`), streams through the `SelectionSummaryGenerator` port,
coalesces deltas, and owns stop/back/save/discard/retry. `LiteRtLmEngine` is the single LiteRT-LM adapter
(lazy CPU load on one executor, pin + file-size checks, `cancelProcess` before `close`).
`SummaryPrompt` + `LlmSummaryGenerator` implement the 2k budget and single-pass/single-level map-reduce.
`GeneratedNoteRepositoryImpl` writes result, rank-ordered sources and an `origin = AI` note in one
`callInTx`. The stateless result screen, route, Navigation 3 factory, EN/ES strings, screenshot states and
the opt-in device test are present.

Out of scope and correctly absent: Ask AI, retrieval/embeddings/HNSW, index writes beyond `ReindexScheduler`
scheduling, other presets as behaviour (they render a localized unavailable state and start no job),
user instruction, suggested title, provenance UI, model download, WorkManager/foreground service, cloud AI,
telemetry, and any account/sync surface.

No schema change (`app/objectbox-models/default.json` unchanged), no dependency change
(`gradle/libs.versions.toml` untouched), no manifest/permission/backup/`init.sh` change, and `feature`/`ui`
do not import `com.thoughts.app.ai`/`com.thoughts.app.data`.

The one recorded deviation is `app/build.gradle.kts` moving `compileOptions` and `jvmToolchain` to Java 21
because LiteRT-LM `0.19.1` ships Java 21 bytecode; it is documented in `ARCHITECTURE.md`,
`docs/technical-discovery.md`, the spec and `PROGRESS.md`. It does not add a dependency or change packaging
inputs beyond the bytecode target.

## Verification actually run or inspected

All Gradle calls went through Git Bash and `scripts/gw.sh` with redirected logs, explicit timeouts and no
daemon reuse. Nothing was committed.

Rerun independently by the validator on this working tree (all after the last source edit at 18:22:09):

- Focused JVM: `bash scripts/gw.sh :app:testDebugUnitTest --tests "com.thoughts.app.ai.prompting.*" --tests "com.thoughts.app.ai.summarization.*" --tests "com.thoughts.app.feature.transform.*"`
  -> `BUILD SUCCESSFUL`; 3 suites / 27 tests / 0 failures / 0 errors (`SummaryPromptTest` 8,
  `LlmSummaryGeneratorTest` 6, `TransformPromptViewModelTest` 13).
- Normal connected suite on `emulator-5554` (`Thoughts_Test`, API 37):
  `ANDROID_SERIAL=emulator-5554 bash scripts/gw.sh :app:connectedDebugAndroidTest` -> `BUILD SUCCESSFUL in 2m 12s`;
  33 tests / 0 failures / 0 errors / 1 skipped (`RealSummaryDeviceTest` self-skips without the opt-in
  argument), including `AppNavigationTest` and `TransformSelectionTest` prompt cases that choose
  `Key insights` and therefore start no inference.
- Opt-in real Gemma test: re-provisioned the pinned 584,417,280-byte
  `gemma3-1b-it-int4.litertlm`, then ran
  `:app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.transform.RealSummaryDeviceTest -Pandroid.testInstrumentationRunnerArguments.thoughtsRealModel=1`
  -> 1 test / 0 failures. Logcat reported `model_load_ms=1152 model_version=gemma-3-1b-it-int4-qat`,
  `first_token_ms=2104 elapsed_ms=2639 source_count=2 map_steps=0 result_chars=65`; the assertion requires
  non-blank Markdown. No seeded note text appeared in logcat.
- `git diff --check` -> exit 0; `git diff --exit-code -- app/objectbox-models/default.json` -> exit 0.
- `com.google.ai.edge.litertlm` appears only in `ai/inference/LiteRtLmEngine.kt`; grep for
  `com.thoughts.app.ai`/`com.thoughts.app.data` in `feature/` and `ui/` returns no matches.

Fresh artifacts from the same working tree, inspected rather than rerun because source modification times
predate the runs:

- Full JVM suite: 39 suites / 269 tests / 0 failures / 0 errors / 1 skipped. New suites:
  `SummaryPromptTest` 8, `LlmSummaryGeneratorTest` 6, `TransformPromptViewModelTest` 13,
  `GeneratedNotePersistenceTest` 2 (real ObjectBox), `AiRepositoryInterruptedJobsTest` 1.
  The validator reread the persistence and interrupted-job test sources and the production transaction;
  they assert one result, rank-ordered sources with title snapshots/excerpts, the `origin = AI` note with
  `aiResultId`/`STALE`, `savedNoteId`, reindex scheduling, and that only non-terminal jobs become `FAILED`.
- Screenshot comparison: 38 previews / 0 failures (TransformSelection 12, with 7 summary states: streaming,
  completed, saved, engine error, unsupported preset, dark, 320 dp/1.3x). The five rendered reference PNGs
  inspected use the `tertiary`/`onTertiary` save pair, `surfaceContainer`/`surfaceContainerHigh` surfaces,
  no clipped text, and >= 48 dp controls.
- Lint: `:app:lintDebug` -> 0 errors / 13 pre-existing warnings (dependency versions, `NotesScreen`
  modifier parameter, data-extraction rules, `ObsoleteSdkInt`, usable space); none from feature sources.

## Validator Checklist

All items passed:

1. Skills loaded (litert-lm, testing-setup, navigation-3, jetpack-compose-performance, edge-to-edge).
2. Scope is Summarize-only; other presets render the unavailable state and create no job; no retrieval,
   embeddings, index writes, instruction or provenance UI.
3. The engine loads only from an installed, pin-matching LLM file whose size matches, off the main thread,
   under a `Mutex` on one single-thread executor; each conversation is closed exactly once and cancellation
   calls `cancelProcess` first; a failed init never caches or closes a live engine.
4. Deltas are coalesced into one immutable state and flushed on completion, so the screen is not recomposed
   per token; the preview is read-only while streaming and only `COMPLETED` makes it editable; save uses the
   edited Markdown.
5. Stop and back cancel the collection, mark `CANCELLED`, clear the draft and write no result; discard writes
   no Note/Result/Source; both are covered by ViewModel tests.
6. Save creates exactly one `origin = AI` note with `aiResultId`/`STALE`, one result, rank-ordered sources
   with title snapshots and ~200-character excerpts, updates `savedNoteId`, and schedules indexing.
7. Missing/blank sources and non-Summarize presets resolve to localized states with no job and no crash;
   unknown preset ids fall back to `summarize`.
8. Long selections go through map-reduce with bounded levels, map failures are fatal, and only the final
   synthesis streams; cancellation stops later stages; `first_token_ms`/`elapsed_ms`/`source_count`/
   `map_steps` are logged in the `ai` layer only.
9. EN/ES strings exist for every state, the preview field is labelled, controls are >= 48 dp, status and
   saved/error text are polite live regions without per-token announcements, and 320 dp/1.3x previews render.
10. Fake-LLM tests cover streaming, cancellation, save and discard; the opt-in real-Gemma test produced a
    summary and recorded first-token latency on the assigned emulator.
11. No schema, dependency, permission, network, backup or `init.sh` change; `feature`/`ui` remain free of
    `ai`/`data` imports.
12. Durable docs (`ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`,
    `docs/risks-and-open-questions.md`) match the code.
13. Evidence is reproducible from this working tree; `feature_list.json` was left at `passing` for the
    orchestrator to advance.

## Findings

- Critical: none.
- High: none.
- Medium: none.
- Low (non-blocking):
  1. Handoff evidence is stale. `feature_list.json` still says the connected suite and the opt-in real
     Gemma test were "NOT RUN" and `PROGRESS.md` still says "Current blocker: No device or emulator is
     attached", although both ran (implementer 18:35/18:38, validator 18:41). The orchestrator must
     replace those lines with the measured results when it records acceptance.
  2. While streaming the dock shows only `Stop`, so `Save` is absent rather than visibly disabled. This is
     a literal deviation from Scenario 1 wording; the outcome (no save during streaming) is identical.
  3. The generated-note title plural is built in `Navigation.kt` from `key.sourceNoteIds.size`, not the
     retained-source count, so a stale/blank dropped id would overstate `generated_summary_title` while
     provenance still covers only the kept notes.
  4. Completion (preview becoming editable, Save/Discard appearing) is not announced politely; only
     `summary_saved`, `summary_error` and the status row are live regions.
  5. The engine-unavailable state renders the large read-only preview field empty above the error, which is
     visually heavy for a terminal-error state.
  6. The `summary_open_setup` button reads "Set up AI" while the error message says "Open AI setup"; both
     are localized but not identical wording.
  7. `TransformPromptViewModel.save()` swallows repository failure, only clearing `saveInProgress`; the user
     sees no error and the preview silently stays. Acceptable for this slice but worth an explicit message.
  8. If the user leaves immediately after `Stop`, the `CANCELLED` write races with `onCleared` (which skips
     its own write once the state is already `CANCELLED`), so the job can remain non-terminal until the next
     session's `failIncompleteJobs` marks it `FAILED`.
  9. No JVM test cancels during a map group (`cancelAfter = 0` covers only the single pass), and the final
     synthesis prompt is not re-budgeted after `MAX_MAP_LEVELS`; both rely on the fake engine's behaviour
     plus the level bound.
  10. No instrumented/Compose UI test drives the streaming/save flow end to end; those screens are covered
      by screenshots, the ViewModel suite and the opt-in real-model test only.

## Security assessment

No new permission, network call, storage surface, IPC or logging of note content. Inference stays offline
against the pinned local pack; the only network operation remains the pre-existing model download. Logs
contain only metrics, counts and the model version (confirmed in the real-model logcat). The route carries
only `Long` ids and a preset string validated to a known `TransformPreset`. Saved content is user-authored
draft text and provenance built from local notes. No blocking security or privacy finding.

## Documentation and evidence accuracy

The durable docs match the implemented boundaries, job lifecycle, map-reduce budget, Java 21 deviation and
CPU-only decision, and they record the measured latency as emulator data rather than a device benchmark.
The only inaccuracy is the stale "NOT RUN"/"no device" text noted above; the orchestrator should refresh it
together with the acceptance status.
