# Independent Validation: ask-ai-chat-ui

- Verdict: **ACCEPT**.
- Date: 2026-11-16 (user session date).
- Reviewer: independent native `validator` subagent following `feature-validator`, its validation rubric/security checklist, `navigation-3` (multiple-back-stacks recipe) and `edge-to-edge`.
- Target: `feature/ask-ai-chat-ui`, base `1bde458773fa27b78af5565f7be40fa8aae6cffb`, issue #37; spec `docs/specs/ask-ai-chat-ui.md`.
- State at review: `passing`. The parent orchestrator owns persisting `accepted`, the feature commit and publication; this review does not merge anything.

## Evidence And Freshness

Independently recomputed the canonical fingerprint over all 355 files under `app/src`: **b4ecd7603e9735973de2d19a19ffe5833968ce36e793cb2d2da4877d8232b7b0**, exactly matching the final implementation evidence. Paths with `/` were sorted ordinally; lines contain path, TAB, lowercase file SHA256, LF; the UTF-8 no-BOM concatenation was SHA256-hashed. No production/test edits occurred during validation.

Inspected raw outputs rather than relying on the implementer summary:

| Check | Inspected result |
| --- | --- |
| JVM XML, `app/build/test-results/testDebugUnitTest` | 56 suites, 420 tests, 0 failures, 0 errors, 1 intentional real-download opt-in skip; 11 new session cases |
| Connected XML, `app/build/outputs/androidTest-results/connected/debug/TEST-Pixel_9(AVD) - 17.xml` | 12 suites, 53 tests, 0 failures, 0 errors, 4 intentional real-model opt-in skips; 7 Ask cases and 9 navigation cases individually inspected |
| Screenshot XML, `app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results` | 46 tests, 0 failures/errors/skips |
| Lint XML, `app/build/reports/lint-results-debug.xml` | 0 errors, 6 warnings; 4 pre-existing and 2 disclosed new Low warnings |
| Final raw log | `C:/Users/JP/AppData/Local/Temp/thoughts-ask-verified-final.log`, `BUILD SUCCESSFUL in 4m 49s`, 117 tasks, connected tests on Pixel_9(AVD) Android17/API37 |
| Diff/schema guards | `git diff --check` passes; schema, main manifest, build dependencies, version catalog and `init.sh` unchanged |

Final command was `ANDROID_SERIAL=emulator-5556 timeout 600 bash scripts/gw.sh :app:testDebugUnitTest :app:lintDebug :app:testDebugScreenshotTestDefaultTestSuite :app:connectedDebugAndroidTest`. Applicable unchanged JVM/screenshot inputs reused already successful up-to-date outputs; changed instrumented sources compiled and the complete device suite executed. Source freshness and raw outputs agree. `emulator-5556` was reserved and device operations serialized. No real-model, physical-device or manual TalkBack result is claimed.

Validator reran the fingerprint and static guards, inspected individual test cases/logs/XML and reviewed the full feature diff including untracked source files. No Gradle/device gate was repeated: no missing, stale or contradictory evidence remained. Inspected `init.sh` still executes wrapper version plus `assembleDebug`, fails on errors and starts no long-running process.

## Contract Review

All eight acceptance scenarios and the nine validator checklist items pass within this UI-only slice:

- Capability/readiness/warm-up gate remains authoritative. Blank/blocked requests do not start generation; busy submission is single-flight.
- One question and one streamed answer are memory-only. Completion flushes immediately; a replacement request contains only the new question and action-time UI language.
- Stop cancels the stream, invalidates old execution tokens and discards the partial answer; clear resets question, composer, answer, language and feedback. A genuinely non-cooperative late-emission test exercises stale output rejection.
- Explicit tab, Back and covering setup navigation clear the retained Ask ViewModel before stack mutation. Reselect does not clear. Composition disposal only unregisters the callback, preserving recreation without a duplicate request.
- Activity recreation and action-time EN/ES/EN snapshots are covered by the debug-only controlled stream host. Session content has no SavedStateHandle, saveable content state, database or file dependency, so process death restores no exchange.
- Production uses `UnavailableAskAnswerGenerator`, not fake answers or ungrounded inference. Grounded retrieval, source disclosure and save remain successor features.
- Failures/unexpected stream endings discard partial text and release busy state. Localized completion/stopped/error feedback is a polite live region; token content is not.
- Independently viewed 320dp/1.3x, 320dp/2x and dark reference PNGs. Clear, Stop and composer are visible without clipping; inset ownership uses consumed Scaffold padding plus IME padding and both activities retain `adjustResize`. The final Back test has a bounded predicate wait for hidden IME, not a fixed sleep.

## Security And Scope

No blocking security findings. User text flows only into memory-only state and Compose Text in this slice. It is not logged, persisted, interpolated into SQL, sent to an external service or passed to a model. Raw exception messages are hidden. The fake stream is confined to a non-exported debug activity and screenshot/test code. No account, permission, dependency, model pin, network, schema or backup-policy change exists. New feature code has no `ai`/`data` import. The workflow-only untracked OpenCode session log must remain excluded from the commit.

Architecture, domain, technical discovery, risks, spec, feature evidence and PROGRESS consistently describe the UI/grounding boundary. Historical accepted evidence is preserved. The required OpenCode launch failed before work with provider HTTP401; authorized native roles were used sequentially and no successful OpenCode implementation is claimed.

## Non-Blocking Low Notes

1. `AskAiViewModel.onCleared` calls an empty superclass method (`EmptySuperCall`, lint). Harmless; optional future cleanup.
2. Debug-only `AskTestActivity` manually supplies configuration locale (`AppBundleLocaleChanges`, lint). This is a controlled test seam, not the production language-selection mechanism.
3. The unavailable feedback says the question can be edited, while submission clears the composer and retains the prior question as a read-only bubble. Starting a replacement question and clearing work correctly; copy such as “Ask another question or clear this session” would be more exact. This does not prevent the specified recovery behavior.

No Critical, High or Medium findings; no repair brief is required. Production answering/source/save, physical bilingual quality and manual accessibility acceptance remain explicitly pending successor work. Recommend parent persist `accepted` and create the feature-only Conventional Commit, excluding session logs and machine-local files.