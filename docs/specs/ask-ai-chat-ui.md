# Feature Implementation Spec: Ask AI question-and-answer UI

## Source Feature

- `id`: `ask-ai-chat-ui`
- `area`: `ask-ai`
- `depends_on`: `ai-readiness-states`, `hybrid-ranking` (both accepted)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`
- Planned on 2026-11-16 against `main` / `1bde458773fa27b78af5565f7be40fa8aae6cffb`; GitHub issue #37.

## Goal

Replace the Ask AI placeholder with the ephemeral, whole-library single-question/answer surface: question entry, one current exchange, streamed answer, Stop, clear session, and discard on navigation away. Establish a cancellable domain stream seam for the next grounded-answer feature. No production answer may be fabricated to demonstrate the UI.

## Non-Goals

- `ask-ai-grounded-answer`: hybrid retrieval invocation, context-only prompts, real LLM generation, insufficient-context judgment, source mapping/disclosure and source-note navigation remain its responsibility.
- `save-answer-as-note`: editing/saving answers, AI Result/Source/Note writes and provenance remain its responsibility.
- Conversation history, follow-up memory, persisted questions/drafts, new models, dependencies, network calls, diagnostics or scope selectors.
- Changes to accepted Transform behavior, summary-language work, ObjectBox schema, model pins, or global AI-job orchestration.

## Job Story

When I open Ask AI, I want to enter one question across All notes, watch and stop an answer, and clear or leave the exchange, so I control a private temporary result without creating a note.

## Users And Permissions

- One local device owner; no accounts or roles. No Android permission is added.
- Existing Ask capability gate and engine warm-up stay authoritative. New requests cannot bypass them.

## Relevant Skills

- `.agents/skills/navigation-3/SKILL.md`: retain the established entry-owned ViewModel factory and multiple-back-stack architecture; inspect its multiple-backstacks recipe for lifecycle implications.
- `.agents/skills/edge-to-edge/SKILL.md`: question composer and Stop must remain usable with IME/system insets, including the nested shell Scaffold.
- Existing JUnit/coroutines, instrumented Compose and AGP preview screenshot infrastructure is sufficient; no testing framework installation or migration is needed.

## Acceptance Scenarios

### 1. Ready and blocked entry

Given Ask capability is unavailable or its warm-up is incomplete,
When Ask AI opens,
Then existing setup/retry feedback remains visible and submission is disabled.
Given Ask is ready and warm,
Then the header, All notes scope, On-device badge, composer and clear-session action are present; whitespace-only submission starts no request.

### 2. One exchange with streaming

Given a ready screen and an injected cancellable stream,
When the user submits a non-blank question,
Then the current exchange replaces any previous question/answer, the question appears right-aligned, progress and Stop appear, and streamed text appears left-aligned.
Then submission is disabled while a request runs (at most one stream per session), and completion shows the complete answer without auto-saving anything.

### 3. Stop and stale events

Given retrieval/generation or partial streaming is active,
When Stop is tapped,
Then its coroutine is cancelled, the entire partial answer is discarded, the question remains visible with localized stopped feedback, and a new question can be submitted.
Then late events from that execution cannot restore discarded content or overwrite a later exchange.

### 4. Clear session

Given idle input, an active request, a completed answer, or a failure,
When clear session is tapped,
Then cancel active work, remove question/answer/error/composer text and return to empty state without repository writes.

### 5. Leave and return

Given an active or answered Ask Session,
When switching to Notes/Transform, using system Back from Ask, or opening AI setup from Ask,
Then cancel active work and discard the entire session; returning to Ask starts empty even though Nav3 keeps its entry ViewModel alive.
Then an explicit navigation away, rather than every recomposition or activity ON_STOP, defines exit. Tapping the already selected Ask tab does not count as leaving.

### 6. Recreation and language snapshot

Given an active exchange with execution language EN,
When the Activity is recreated or the current UI language changes to ES,
Then the retained exchange and request keep their original language and are not restarted or translated.
When the user submits a new question (or retries, if Retry is implemented),
Then capture current UI language at that action and send ES in a fresh request containing no previous exchange.
Given process death,
Then no Ask Session is restored from saved state, database or disk.

### 7. Honest production seam and failures

Given the production app before `ask-ai-grounded-answer` is implemented,
When a ready user submits a question,
Then show localized visible feedback that answering is not available yet and allow editing/clearing or starting another question; never stream a canned or ungrounded answer.
Given an injected failed or unexpectedly ended stream,
Then exit the busy state, discard partial output, expose localized failure/recovery feedback and allow a new request. Do not display raw exception messages or log questions.

### 8. Accessible layout

Given a narrow screen, dark theme or large text,
Then header, scrollable exchange, composer and Stop remain usable with 48 dp targets and readable contrast; input remains above the keyboard.
Then completion/error/stopped feedback has polite accessibility semantics; token-by-token content is not a live-region announcement.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `docs/build-brief.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `DESIGN.md`: revised scope, session state, language and verification requirements.
- `ARCHITECTURE.md`: `ui -> feature -> domain <- ai/data`, existing navigation and inset ownership.
- `app/src/main/kotlin/com/thoughts/app/ui/askai/AskAiScreen.kt`: stateless placeholder; only setup gate, intro and On-device badge exist.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt`: Ask entry resolves AiSetupViewModel and warm-up; each tab retains its own back stack/ViewModel store; `AppNavigator` owns tab, push and back actions.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt`, `AiSetupUiState.kt`: domain-only Hilt entry point and `askGate.actionEnabled` contract.
- `app/src/main/kotlin/com/thoughts/app/domain/ai/SelectionSummary.kt`, `feature/transform/TransformPromptViewModel.kt`: domain event stream, explicit factory, StateFlow and coalesced text precedent.
- `app/src/main/kotlin/com/thoughts/app/ui/transform/TransformScreen.kt`: nested Scaffold and fixed-header/scrollable-content pattern.
- `app/src/main/AndroidManifest.xml`: MainActivity already has `adjustResize`; retain permissions/backup policy.
- `app/src/debug/kotlin/com/thoughts/app/transform/SummaryTestActivity.kt`: non-exported debug composition-root override reapplied on recreation; never fake production inference.
- `app/src/androidTest/kotlin/com/thoughts/app/navigation/AppNavigationTest.kt`: existing Compose navigation harness and per-test library/setup cleanup.
- `app/src/screenshotTest/kotlin/com/thoughts/app/ui/AppShellScreenshotTest.kt`: existing Ask notes-only preview and screenshot references.
- `app/build.gradle.kts`, `gradle/libs.versions.toml`, EN/ES `strings.xml`: available testing dependencies, AGP screenshot suite and localized copy.

### Existing Patterns And Gaps

- No Ask ViewModel, request/event port, question composer or answer-generation adapter exists. HybridRetriever is exposed but is deliberately not called by this UI slice.
- Nav3 retains hidden entry ViewModels: relying on `onCleared` alone will leak an Ask Session across tab switches. Conversely, unconditional composition disposal can erase state during configuration recreation.
- Test with explicit fake stream injection at the application composition root, following SummaryTestActivity; release application must never contain test answers.

## Technical Approach

1. Add a small pure-domain Ask request/event/generator contract under `domain/ai`: one question and captured language only; retrieval/generation stages, deltas, completion and typed failure. No previous messages, Android/runtime types or persistence contract.
2. Add `feature/askai/AskAiViewModel` and immutable UI state with IDLE, RETRIEVING/GENERATING (including streaming), ANSWERED, CANCELLED and FAILED states. Its explicit factory receives a generator and any existing read-only note observation needed for suggestions.
3. Keep one generation Job, invalidate each execution on Stop/clear/exit/replacement, and guard late callbacks. A failed/ended stream must not leave controls busy. Bound UI updates using the existing approximately 50 ms coalescing pattern or equivalent; always flush final completion immediately.
4. Request language is a parameter from the current UI configuration at submit/retry, never a constructor-captured locale. Retain active/existing session state across recreation with its entry ViewModel, and never use SavedStateHandle or rememberSaveable for question/answer content.
5. Wire an honest unavailable production implementation through the narrowest domain seam/composition root. It performs no retrieval, model loading, network or storage writes; a typed unavailable state gives localized user feedback. The successor replaces this implementation. Do not add fake source count or insufficient-information claims.
6. Add an explicit navigation-exit hook based on the selected/current route or navigator actions. It must reset the retained Ask ViewModel for tab/back/setup exits while preserving configuration recreation. Account for an Ask route covered by a nested destination; test visible behavior rather than relying on a single lifecycle callback.
7. Pair `AskAiRoute` with a stateless screen, preserving `ask_ai_screen`. Keep existing readiness/warm-up and setup route. Disable Send while busy/blocked/blank, but keep Stop/clear available while appropriate. Provide Copy only for a complete answer if included; Save and Sources controls wait for their owning features.
8. Empty state may offer up to three localized question templates using actual active note titles/tags, following DESIGN.md. Never invent notes or start inference on suggestion tap; filling the composer is sufficient. With no usable titles, show the explanatory empty state without fabricated suggestions.

## Expected File Changes

- Create `domain/ai/AskAnswer.kt` (name may follow repository conventions): request/events and cancellable port.
- Create `feature/askai/AskAiViewModel.kt` and `AskAiUiState.kt`; create `ui/askai/AskAiRoute.kt`; replace placeholder `ui/askai/AskAiScreen.kt`.
- Modify `Navigation.kt` for factory, stream override and explicit visible-route exit cleanup; modify `feature/ai/AiEntryPoint.kt` / DI only if required by the chosen domain-only provider.
- Add EN/ES strings and reuse vector assets where possible; add only necessary action assets.
- Add/extend a non-exported debug-only Ask test host and its debug manifest, plus `androidTest/.../askai/AskAiTest.kt` and focused `AppNavigationTest` cases as needed.
- Add `test/.../feature/askai/AskAiViewModelTest.kt` with a controlled stream fake; add screenshot previews and reference PNGs; update existing Ask preview call sites.
- Update harness and durable docs described below. No main manifest/dependency/schema/model/runtime change is expected.

## Visual Design Impact

- UI involved: yes; use `DESIGN.md` Ask AI, colors, typography, shapes, insets and accessibility baseline. No new design artifact is needed.
- Header contains Ask AI, All notes, clear session; On-device badge remains. One question bubble uses the primary-container pair on the right, one answer bubble the surface-container pair on the left.
- Use 16 dp margins, rounded tonal containers and a scrollable exchange above a keyboard-safe composer. Progress is inline, never modal. Stop stays visible during retrieval and streaming.
- Preview empty ready, blocked, streaming, answered, stopped/failure, dark, and 320 dp/1.3x; include a 320 dp/2x critical-control layout check without imposing a tablet redesign.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update for Ask domain seam, entry ViewModel, route-exit cleanup and production unavailable adapter boundary.
- `CONSTRAINTS.md`: not needed; existing offline/layer/privacy rules suffice.
- `AGENTS.md`: not needed; startup and verification policy do not change.
- `docs/domain-model.md` / `docs/technical-discovery.md`: concise as-built clarification where needed, explicitly distinguish UI readiness from future grounded answering.
- `docs/risks-and-open-questions.md`: record the remaining production-answer/source/save and physical bilingual acceptance gaps; preserve existing summary-language blocker.
- `PROGRESS.md` / `feature_list.json`: update only this feature, record raw verification freshness and independent acceptance separately; preserve historical accepted evidence.

## Implementation Plan And Tasks

1. Confirm the parent-provided worktree startup baseline succeeded; repair baseline blockers before product edits.
2. Implement domain stream seam and honest unavailable default; implement/test session state, cancellation, stale-event protection and locale capture.
3. Wire navigation and readiness without breaking recreation; implement screen, EN/ES copy and inset/accessibility behavior.
4. Add controlled debug host, Compose integration/navigation checks and focused screenshot previews; generate and inspect references.
5. Run required checks, inspect results and guards, update durable state/evidence, then hand to independent validator without committing.

- [x] Domain contract and default are offline, non-persistent and honest.
- [x] One retained exchange, per-execution locale and all cancellation/reset paths are implemented.
- [x] UI, navigation, recreation and accessibility scenarios have focused coverage.
- [x] Required checks ran with raw evidence, state and docs updated.

## Verification Plan

- Startup: `./init.sh` executes `gradlew --version` and `assembleDebug`; it starts no long-running process. Parent may supply the actual successful baseline for this unchanged base/worktree.
- Post-change: `bash scripts/gw.sh :app:testDebugUnitTest :app:lintDebug`; no redundant assembleDebug because unit checks compile the changed debug variant.
- JVM tests: blank/blocked submission, stages/deltas/final flush, replacement without history, single-flight, Stop discarding partial, clear/leave during each terminal/running state, errors/empty stream, late emissions and per-execution locale in both EN/ES directions. Verify no persistence dependency or write exists.
- Instrumented: discover an available device (do not assume its identity); serialize `ANDROID_SERIAL=<actual> bash scripts/gw.sh :app:connectedDebugAndroidTest`. Add controlled stream cases for displayed question/answer/progress, Stop clearing partial, second question replacing exchange, clear while active/answered, tab and Back exit, setup navigation exit, Activity recreation retention and changing locale for the next request. Existing AppNavigationTest remains green.
- Screenshots: `bash scripts/gw.sh :app:updateDebugScreenshotTestDefaultTestSuite`, visually inspect affected PNGs, then `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite`; commit only intentional changed/new reference PNGs. Existing previews must compile.
- Check 320 dp width, 1.3x/2x controls and keyboard composer/Stop usability via focused Compose configuration tests or actual device observation; distinguish automated checks from unrun manual TalkBack/physical acceptance.
- Every Gradle shell call: explicit 600 s timeout, redirected raw log and inspected tail. Record devices and source freshness. A missing device is a verification blocker to report, never a passing Compose result.
- Guards: `git diff --check`, unchanged ObjectBox schema/model pins/build dependencies/main permissions/backup, no ai/data imports in feature, no question/content logging and no fake production answers.
- Existing Compose device harness is the persistent end-to-end UI path; use it instead of adding UIAutomator, Robolectric or another testing stack. Default checks never download/load real models.

## Evidence To Capture

- Base SHA plus post-change `app/src` canonical fingerprint or equivalent exact source freshness; command exit status, log paths, test counts/failures/skips, lint warnings and screenshot result counts.
- Actual device serial/model/API for instrumented results; exact named tests covering all session exits and recreation, EN/ES request snapshots, Stop and replacement.
- Changed references and visual inspection notes; honest remaining production answering/source/save boundary and physical/manual accessibility limits.
- Workflow note: required independent opencode session `ses_e19b8a24cffeEBoprayA4HOMjb` was launched but failed HTTP 401 before work because its provider key expired; native sequential role agents are the authorized fallback, not successful opencode implementation evidence.

## Validator Checklist

- [ ] UI matches the feature scope and all acceptance scenarios; no follow-up/history/save/grounding scope creep.
- [ ] Existing readiness/setup/warm-up behavior remains and blocked/blank input starts nothing.
- [ ] Stop/clear/exit invalidate stale output, cancel active work and never save data.
- [ ] Tab, Back and covered-route exits clear the retained ViewModel; Activity recreation retains the active exchange without a restart.
- [ ] New requests capture current locale and contain no previous messages; no session content persists across process death.
- [ ] Production default is visibly unavailable with localized recovery, never a fake or ungrounded answer.
- [ ] Required raw JVM, lint, Compose/navigation and screenshot evidence is fresh and accurately reported; no invented physical/TalkBack results.
- [ ] Accessibility/IME/320 dp checks and intentional references were inspected; no schema/dependency/privacy regression.
- [ ] Harness/docs distinguish implementer `passing` from validator `accepted`; historical evidence is preserved and repository stays restartable.
## Implementer Evidence (2026-11-16)

Implemented and self-verified to `passing`; independent acceptance remains separate. Final gate and
raw evidence are in PROGRESS.md Session 043 and this feature record. All required checks passed:
420 JVM tests (1 intentional skip), 53 device tests (4 intentional skips), 46 screenshot comparisons,
0 lint errors / 6 warnings (two new Low warnings disclosed). Device: emulator-5556, Pixel_9 AVD,
Android17/API37. Final source fingerprint (355 app/src files):
`b4ecd7603e9735973de2d19a19ffe5833968ce36e793cb2d2da4877d8232b7b0`.

Changed references under `app/src/screenshotTestDefaultDebug/reference/com/thoughts/app/ui/`:

- `AppShellScreenshotTestKt/AskAiScreenPreview_ask-ai_5d3785b6_0.png`
- `AskAiScreenshotTestKt/AskReadyPreview_ask-ready_0cc1d05f_0.png`
- `AskAiScreenshotTestKt/AskStreamingPreview_ask-streaming_2ed01cc5_0.png`
- `AskAiScreenshotTestKt/AskAnsweredPreview_ask-answered_0bb716e9_0.png`
- `AskAiScreenshotTestKt/AskStoppedPreview_ask-stopped_24b39a85_0.png`
- `AskAiScreenshotTestKt/AskUnavailablePreview_ask-unavailable_2f9679c5_0.png`
- `AskAiScreenshotTestKt/AskDarkPreview_ask-dark_60d580df_0.png`
- `AskAiScreenshotTestKt/AskNarrowPreview_ask-narrow_068f1730_0.png`
- `AskAiScreenshotTestKt/AskLargeTextPreview_ask-large-text_49b8198c_0.png`

All affected references were visually inspected, including 320dp/1.3x/2x critical controls.
Manual TalkBack and physical bilingual/grounded-model acceptance were not performed in this UI slice.
