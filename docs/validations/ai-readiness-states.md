# Validation: ai-readiness-states

- Feature id: `ai-readiness-states`
- Worktree / branch: `my_thoughts-worktrees/ai-readiness-states` / uncommitted working tree
- Base commit: `72cc6a6` (`main` tip) plus the planner spec and uncommitted implementation
- Spec: `docs/specs/ai-readiness-states.md`
- Validated on: 2026-11-10 (independent feature-validator subagent)
- Verdict: **accept**

## Skills loaded

The validator loaded and applied `feature-validator` plus the spec's required skills:
`testing-setup`, `navigation-3`, `edge-to-edge`, and `jetpack-compose-performance`. The implementation
matches their rules (per-entry ViewModel scoping, a single inset owner, one flow collection per route,
stable list keys).

## Scope assessment

In scope and implemented: the pure capability-aware `deriveAiReadiness` and its blockers; the
`PinnedModelPack.matchesInstalled` pin comparison; immediate revision-counter observation on
`ModelPackRepository`/`IndexManifestRepository` with no schema change; the `domain/setup` ports
(`AiEngineWarmup`, `ModelSetup`, `LicenseAcceptanceStore`); the application-scoped, single-flight
`ModelSetupCoordinator` (LLM then EMBEDDING, cancellable); the metadata-only
`InstalledPackEngineWarmup` (`Cold/Warming/Warm/FAILED{NOT_INSTALLED,STALE_PACK}`); the DataStore
license acceptance store (`ai_setup.preferences_pb`, `gemma_terms_accepted_at`); `AiSetupUiState`/
`AiSetupViewModel`/`AiEntryPoint`; the nested `AiSetup` route and stateless setup screen; the shared
`AiSetupGate`; Transform/Ask gating and the Settings readiness rows plus `Open AI setup`; EN/ES
strings including the byte-exact `translatable="false"` Gemma notice; JVM, instrumented, and
screenshot coverage; and the required durable-doc updates.

Out of scope and correctly absent: no model load, inference, embeddings, retrieval, indexing,
WorkManager/worker/notification, foreground service, new dependency, permission, manifest, backup,
`init.sh`, or ObjectBox schema change. `app/objectbox-models/default.json` content is identical to
HEAD (CRLF-normalized hash `F753F4...90F1`). `feature` and `ui` do not import `ai`/`data`, and the
downloader is reached only through `domain/setup` ports.

## Verification actually run

All Gradle calls were made from Git Bash (`C:\Program Files\Git\bin\bash.exe`) through
`scripts/gw.sh` with redirected logs and explicit timeouts. Device-backed tests were not rerun
because the recorded connected/screenshot/lint reports are from the same unchanged working tree and
are newer than the last source edit (`2026-11-10 01:15:23`); this follows the project's evidence-first
policy.

| Command / check | Result | Evidence |
| --- | --- | --- |
| `./init.sh` (validator rerun) | exit 0 | `BUILD SUCCESSFUL in 9s`, `Baseline verification passed.` |
| `bash scripts/gw.sh :app:testDebugUnitTest --rerun` (validator rerun) | BUILD SUCCESSFUL | 34 suites / 239 tests / 0 failures / 0 errors / 1 skipped (`RealModelPackDownloadTest`, 0.003 s, offline) |
| Focused new suites (validator rerun) | 7 suites / 43 tests / 0 failures | `AiReadinessTest` 14, `AiSetupViewModelTest` 7, `ModelSetupCoordinatorTest` 4, `InstalledPackEngineWarmupTest` 9, `DataStoreLicenseAcceptanceStoreTest` 4, `ModelPackRepositoryTest` 3, `IndexManifestRepositoryTest` 2 |
| Connected XML inspection | 32 tests / 0 failures / 0 errors | `AiSetupTest` 6, `AppNavigationTest` 9, `TransformSelectionTest` 6, `HomeSearchTest` 3, `NoteEditorCrudTest` 3, `TagManagementTest` 5; `device=emulator-5554`; XML written 01:16:55 |
| Screenshot report inspection | 32 / 32 passed, `diffPercent 0.0` | AiSetup 7, AppShell 5, Notes 14, Transform 6; 7 new AI-setup references, 2 updated (Ask AI, Settings); report written 01:19:31 |
| `bash scripts/gw.sh :app:lintDebug` report | 0 errors / 13 warnings | all pre-existing; none from feature sources; report written 01:20:16 |
| `git diff --exit-code -- app/objectbox-models/default.json` | exit 0 | schema unchanged |
| `git diff --check` | exit 0 | whitespace clean |
| Scope guards | pass | no `import com.thoughts.app.(ai\|data)` in `feature/`/`ui/`; no `ModelPackDownloader` in `feature/`; no download call in `androidTest`; no manifest/build/dependency/backup/init change |

Pixel audit of the new and changed references found 0 px of `#E8DEF8`, `#4A4458`, `#FFD8E4`,
`#31111D` (no Material baseline lavender/pink).

## Spec conformance

| Validator checklist item | Result |
| --- | --- |
| Required skills loaded | pass - loaded and applied |
| `deriveAiReadiness` pure/total, rules matrix, Transform independent of embedding/index, Ask needs both + markers | pass - `AiReadiness.kt:62-118`; 14 tests cover no rows, LLM-only, both/no-index, ready, corrupt/failed, duplicate, blank id, zero HNSW |
| `NOTES_ONLY` / `DEGRADED` / `READY` / `WARMING` reachable and rendered | pass - state, ViewModel, screenshot, and connected coverage |
| License required before first download in UI and ViewModel, DataStore persistence, verbatim notice + link | pass - `canDownload` and `downloadAll()` persist acceptance before starting; `ai_setup.preferences_pb` |
| Setup reachable from Settings and every disabled AI action; Download/Cancel/Retry/Not now | pass - `AiSetup` pushed from Settings, Transform gate, Ask gate; back returns to origin |
| LLM -> EMBEDDING, single-flight, survives leaving screen, Cancel keeps partial | pass - `ModelSetupCoordinator` on `@ApplicationScope`; tests prove order/skip/single-flight/cancel partial |
| Gated AI actions with reason + CTA; warming visible; engine-failure retry | pass - warming label and disabled action; failure retry into setup (copy nuance: see L1) |
| `observeAll()`/`observe()` immediate first emission; schema byte-identical | pass - real-ObjectBox observation tests; normalized schema hash matches HEAD |
| No model load/inference/embedding/indexing/WorkManager/new dep/permission/manifest/backup/init change | pass - verified by diff and repo search |
| `feature`/`ui` boundaries; downloader only via `domain/setup` | pass |
| EN/ES strings, byte-exact non-translatable notice, test tags/semantics | pass - 22 spec tags present; EN/ES key parity |
| Unit/connected/screenshot/lint/schema/whitespace evidence; no real download | pass - no test taps the enabled Download action |
| Durable docs reflect behavior | pass - ARCHITECTURE/CONTEXT/DESIGN/domain-model/technical-discovery/risks updated consistently |

All acceptance scenarios S1-S8 are substantively satisfied by named tests or inspected screens. The
capability-aware reading of product `READY` (only when both capabilities are ready, therefore
unreachable in production until `embedding-pipeline` seeds the index markers) is documented in the
spec and durable docs.

## Findings

Critical / High / Medium: **none**.

Low (non-blocking, recorded for a future copy/test polish pass):

- **L1 - Gate copy vs. spec scenario wording.** `AiSetupGate` renders the spec's generic gate strings
  (`ai_setup_gate_transform_blocked` / `ai_setup_gate_ask_blocked`), while Scenarios 4 and 6 mention
  blocker-specific wording. The blocker text is shown on the setup and Settings capability rows. The
  implementation follows the spec's strings table; reconcile the two scenario lines or switch the
  gate to `blockerRes` and regenerate the Ask AI reference.
- **L2 - Duplicated "Your notes are unchanged."** `ai_setup_download_failed` already ends with it and
  the error banner also appends `ai_setup_notes_unchanged`. Show the extra line only for storage
  errors or remove it from one side.
- **L3 - Percent text.** The downloading row shows bytes plus a progress bar; the percent is exposed
  only via `stateDescription`, while the spec bullet mentions `%` in the visible label.
- **L4 - Cancel/resume label.** After Cancel the row returns to Not downloaded and the primary
  "Download models" button resumes via the partial; the spec scenario calls it "Try again".
- **L5 - Size unit base.** `formatShortFileSize` is SI, so the total renders about 764 MB rather than
  the spec/DESIGN "~728 MB" MiB figure.
- **L6 - Evidence dates.** Implementation evidence is dated `2026-11-09`; the fresh validation runs
  are `2026-11-10`. The acceptance entry records the validator date.
- **L7 - Test name.** `AiReadinessTest.unknownRolesAndAbsentRowsAreTolerated` does not exercise an
  unknown role because the enum has only `LLM`/`EMBEDDING`; rename or comment.

## Residual risks

- Warm-up is a compiled-pin metadata handshake, not a model load; the first inference feature must
  replace the binding behind `AiEngineWarmup` and keep the visible `Warming -> Warm/Failed` contract.
- Product `READY` stays unreachable in production until `embedding-pipeline` writes
  `embeddingModelId`/`hnswIndexVersion`.
- The download session survives screen changes but not process death; there is no background progress
  or completion signal.
- No Wi-Fi/metered detection; acceptance is local and revocable only by clearing app data; the terms
  link leaves the app.
- Instrumented and unit tests must never start a real download (review rule already recorded).

## Acceptance

The independent validator returned **accept** with no Critical/High/Medium findings and 13/13
checklist items passing. The orchestrator persisted `accepted` in `feature_list.json`, recorded this
validation, and updated `PROGRESS.md`. No product code changed after validation.
