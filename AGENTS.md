# Project Agent Instructions

Thoughts is a native Android notes app with fully offline, on-device summaries and grounded library questions; users may save reviewed AI results as notes.

## Read First

- `CONTEXT.md` - domain language and rejected terms.
- `docs/build-brief.md` - product goals, non-goals, MVP slice, and validation.
- `docs/domain-model.md` - entities, relationships, states, and edge cases.
- `docs/risks-and-open-questions.md` - current risks and blockers.
- `docs/technical-discovery.md` - stack, models, retrieval, storage, and constraints.
- `DESIGN.md` - visual direction, core screens, and accessibility baseline.

Read optional docs only when relevant:

- `docs/adr/` - when a decision might contradict an accepted decision.
- `docs/user-and-access-model.md` - only if a future change introduces accounts, sharing, or roles. The MVP has none.

## Current Stack

- Kotlin and Jetpack Compose, Material 3, `minSdk 29`, single `:app` module (`com.thoughts.app`).
- AGP `9.5.1`, Gradle `9.9.0`, built-in Kotlin `2.3.20`, Hilt `2.60.1` through KSP, ObjectBox `5.4.2`, Navigation 3.
- LiteRT-LM 0.19.1 CPU with the pinned standard Gemma 4 E2B IT artifact for generation.
- MediaPipe Text Embedder with EmbeddingGemma 300M for embeddings.
- ObjectBox with HNSW for storage and vector search.
- No backend, accounts, sync, or cloud AI.
- Package boundaries and build constraints are recorded in `ARCHITECTURE.md`.

## Revised MVP

- Follow the discovery agreed on `2026-11-12` in `docs/build-brief.md`. `summarize-selection` is accepted and merged into `main`; new requirements are separate unfinished features, not retroactive acceptance.
- Transform offers Summarize only. Key insights, Action items, Timeline, and the dedicated Generate note action are deferred; remove their controls. Saving summaries as notes remains included; saving Ask AI answers is deferred.
- Multi-note summaries always retain a section per source, including related and unrelated notes. Do not reject unrelated selections or invent relationships; preserve source identity through long-input processing.
- Each new execution, including Retry, uses the current UI language. Running generations and existing drafts keep their initial language. Inspect state, snapshots, requests, and generation before diagnosing caching; repeated valid text is acceptable.
- Keep the existing Ask AI question/answer scope, hybrid retrieval, grounded answers and sources. Ask AI answers stay ephemeral; no save-as-note action is in the MVP. Add no conversational capabilities.
- Owner-authorized split (`2026-11-17`): `ask-ai-answer-pipeline` is an engineering contract for invocation/context/sources/request-language/lifecycle; Offline may depend on its independent acceptance. It does not certify generated grounding, semantic refusal or output language. Preserve the blocked original grounding/summary-language evidence; `generation-model-qualification` resolves real quality near the end, and final physical MVP acceptance explicitly requires grounding, qualification and all original gates. No production model picker/multiple-download flow is included.
- Owner scope reduction (`2026-11-17`): `save-answer-as-note` is deferred and removed from executable features/dependencies. This current scope overrides earlier discovery/design references to saving Ask AI answers. Summary saving, grounded Ask answers/sources and final model/language gates remain required; preserve historical specs/evidence.
- Owner scope reduction (`2026-11-17`): `generated-note-provenance` UI (badge/source-count disclosure and deleted-source display for saved notes) is deferred outside the MVP. Existing origin/AI Sources storage, summary saving and on-demand Ask AI sources remain intact. This overrides earlier discovery/design requirements for the saved-note provenance screen; preserve accepted implementation evidence.
- Keep index state, reindex, previously planned recovery and accessibility. Advanced diagnostics, stress suites, and exhaustive benchmarks/comparisons are deferred.
- Final acceptance uses a compatible physical phone in airplane mode and a small agreed bilingual set with expected facts/sources. Record the actual device/revision/model versions; timings are informative, without the former numeric gates or a mandatory Redmi model.

## Build And Verification

- Baseline gate: `./init.sh` runs `gradlew --version` plus `assembleDebug` and never starts long-running processes.
- Agent Gradle calls go through `bash scripts/gw.sh <tasks>`; it adds `--no-daemon --console=plain`. Redirect output to a log file and read the tail; never pipe `gradlew` through PowerShell.
- Unit tests: `bash scripts/gw.sh :app:testDebugUnitTest`. Instrumented tests: `bash scripts/gw.sh :app:connectedDebugAndroidTest` (needs an available Android device or emulator); navigation behavior is covered by `AppNavigationTest` inside that task. Worktrees do not isolate devices, emulators, ADB, or installed app data: run device-backed tests serially unless each session has an exclusively assigned device, selected through `ANDROID_SERIAL`. Do not assume a particular device or emulator name.
- Screenshot tests: `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` compares against the references in `app/src/screenshotTestDefaultDebug/reference/`; regenerate them with `bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite` and commit the changed images.
- Windows failure mode: if a build prints `BUILD SUCCESSFUL` but the call does not return, a daemon descendant is holding it open. Run `./gradlew --status`, stop the reported daemon, and do not treat it as a build failure.
- Give every Gradle shell call an explicit timeout; 600 s is enough for this repo.
- Run `./init.sh` as the startup baseline. After changes, avoid a separate `assembleDebug` when the required post-change test task already compiles the affected app variant's sources and resources; run it separately when packaging is relevant or no selected test compiles that variant. Validators should inspect the raw implementation evidence and rerun only focused checks whose evidence is missing, stale, or contradictory. Evidence should name the source revision or working-tree state so freshness is verifiable. A fresh device-backed result can be reused when the tested implementation and test code are unchanged.
- `local.properties` is machine-specific and git-ignored; never commit it.
- Configuration cache stays disabled while ObjectBox 5.x is in use, and ObjectBox code generation runs through `com.android.legacy-kapt`.

## Skill Loading

- Before planning a feature, load the skills from `.agents/skills/` whose descriptions match the feature area.
- Record the selected skills in the spec under `## Relevant Skills`.
- Implementers and validators must load the skills listed in the spec before doing their work.

## Startup Workflow

Before writing code:

1. Confirm the working directory with `pwd`.
2. Read `PROGRESS.md` for the current verified state and next step.
3. Read `feature_list.json` and pick the first ready `not_started` feature in list order whose dependencies are `accepted`. `passing` means implementer self-verification, not independent acceptance.
4. Run `./init.sh`.
5. If baseline verification fails, fix the baseline before adding new feature work.

## Working Rules

- Work on one feature at a time.
- Do not mark a feature `passing` just because code was added.
- Preserve accepted feature records and evidence. `feature_list.json` contains active MVP work plus accepted history; deferred ids are recorded in `PROGRESS.md` and must not be selected automatically. Refresh a pending feature spec if it conflicts with revised discovery before implementation; accepted specs remain historical evidence.
- Keep changes inside the selected feature scope unless a blocker requires a narrow supporting fix.
- Do not silently change verification rules during implementation.
- Do not reopen product discovery unless the discovery docs are missing or contradictory enough to block the work.
- Keep inference offline after the one-time model download.
- Do not add cloud AI, accounts, sync, voice, images, rich-text editing, or folders. They are explicit non-goals.
- Treat every AI result as a draft until the user saves it.
- Update durable repo artifacts instead of relying on chat summaries.

## Required Artifacts

- `feature_list.json`: source of truth for feature state.
- `PROGRESS.md`: current verified state and lightweight session log.
- `init.sh`: standard startup and verification path.

## Definition Of Done

A feature is done only when all are true:

- target behavior is implemented,
- required verification actually ran,
- evidence is recorded in `feature_list.json` or `PROGRESS.md`,
- the repository remains restartable from the standard startup path,
- relevant docs are updated if product behavior, domain rules, API, or verification changed.

## End Of Session

Before ending a session:

1. Update `PROGRESS.md`.
2. Update `feature_list.json`.
3. Record unresolved risks or blockers.
4. Leave the repo clean enough for the next session to run `./init.sh` immediately.

## Approved pending language/model clarification (2026-11-20)

The approved contract in docs/build-brief.md overrides earlier ambiguity: English/Spanish explicitly chosen in Settings, device-independent, English default; new AI runs use that setting and existing runs/drafts retain snapshots. All notes remain eligible; Ask/Transform display persistent best-effort cross-language guidance. Qualify same-language EN and ES flows. Gemma4 E2B is selected for integration, not yet accepted; preserve historical failed output evidence. Track UI implementation as app-language-and-ai-guidance; do not treat this documentation change as implementation or unblock original semantic gates automatically.
