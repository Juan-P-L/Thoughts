# Feature Implementation Spec: Ask AI answer pipeline and context sources

## Source Feature

- `id`: `ask-ai-answer-pipeline`; `area`: `ask-ai`; source: `feature_list.json`.
- Planning status: `not_started`; dependencies `hybrid-ranking`, `ask-ai-chat-ui` are accepted.
- Owner authorized this explicit engineering/semantic-quality split on 2026-11-17.
- Existing work: `feature/ask-ai-grounded-answer` sibling worktree, base
  `1a3eae61a4f4f167cdea75757d882cf456580452`, issue #39. Continue there as owner directed;
  parent owns topology/issue updates. No new implementation or evidence is implied by the split.
- Current inherited implementation: 370 app/src files, canonical SHA256
  `7f7d973bf4ce2f947af7d29fd6b48711da0d720c75fb2dc327bb965de67f9f2a`.
- Split startup baseline: `timeout 600 bash ./init.sh`, exit0, BUILD SUCCESSFUL12s,
  `C:/Users/JP/AppData/Local/Temp/thoughts-pipeline-split-baseline.log`.

## Goal

Independently verify and finish the already implemented single-question engineering path: local
hybrid retrieval, validated bounded context, real LLM invocation, streamed draft, deterministic empty
context refusal, frozen request language, cancellation and app-owned context source disclosure/opening.
This slice enables development of Save and Offline without certifying generated semantic quality.

## Non-Goals

- Claiming correct real answers, semantic missing-fact refusal or generated output language: original
  `ask-ai-grounded-answer` and `summary-language-per-execution` remain blocked; their original gates
  and failure history stand. `generation-model-qualification` must resolve them before final acceptance.
- Saving/editing drafts, persisted Ask jobs/history, model selection/download UI, model/pin/runtime
  upgrades, context expansion, retrieval tuning or copying diagnostic prompt experiments into production.
- Weakening original fixtures/assertions or changing accepted feature statuses/evidence.

## Job Story And Users

When developing the offline notes workflow, the single device owner needs a functioning local draft
pipeline with inspectable context and predictable lifecycle, so the remaining app pieces can be built
and reviewed while final model fidelity is still an explicit open gate. No accounts/new permissions.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md`: existing native adapter, owner executor, fresh conversations,
  cancellation/cleanup; repository pins and layers override sample model/dependency choices.
- `.agents/skills/navigation-3/SKILL.md`: typed NoteEditor routing, entry-scoped ViewModel retention,
  explicit Ask exit clearing and safe source-open callbacks. No navigation migration is required.
- Planner used `feature-spec`; implementer and validator load both area skills before work.

## Acceptance Scenarios

### 1. Real composition and bounded context

Given usable current source chunks and ready setup, when submitting one question, then production DI
runs HybridRetriever and the existing real LlmEngine rather than a demonstration generator. Before
native invocation the immutable request contains the current question/language and only retained
validated context; full estimated system+JSON+question+512 output reserve fits 2,048 tokens.
A deterministic fake engine proves delta order, bounded completion and exact source mapping. An
actual native-boundary artifact proves the real wiring/request shape, not the correctness of its text.

### 2. Deterministic no-context and input rejection

Given empty, invalid, stale, deleted or non-fitting context, when submitting a fitting question, then
complete with the exact app-owned EN/ES insufficient-information response and no sources/LLM call.
Given a question that cannot fit by itself, then emit localized request-too-long failure before query
embedding or generation. Never truncate the question or pretend an oversized request proves absent facts.

### 3. Sources are supplied context, not verified citations

Given completed retained context, when Sources expands, then show ranked distinct note snapshots,
chunk ids and excerpts corresponding exactly to the request. Sources start collapsed. App-owned ids
control navigation. Recheck an active source before opening NoteEditor; missing/deleted sources show
unavailable feedback without creating a note. Opening the current version of an edited note does not
rewrite the completed draft/snapshot. Returning from the editor finds a cleared Ask exchange.

### 4. Language and lifecycle

Given an English running request/draft, when UI changes to Spanish, then that execution snapshot
stays unchanged. A new execution captures Spanish, then a later new one English, with no prior turns.
This proves request-language selection, not that the pinned model obeys it. Stop/clear/exit/new request
clear partial text/sources/expanded state and invalidate late producer or source-open callbacks;
configuration recreation retains the current exchange. Failures clear partial text and source metadata.

### 5. Runtime observation and diagnostic isolation

Given opt-in synthetic native observation, when a real request is made, then actual createConversation
and sendMessageAsync arguments can be reviewed privately with no production note/question logging.
Ordinary debug has no callback installed; release has no callback state/content capture. The callback
is cleared even on failure/cancellation. Experimental typed/few-shot/alternate protocol code remains
explicitly opt-in test-only or is removed from the deliverable; none enters product prompts/controls.

### 6. Honest independent acceptance

Given reproduced real semantic failures on emulator and physical phone, when this pipeline is
accepted, then all failed cases and original BLOCK remain discoverable and unchanged. No fake test
or corrected request/configuration is represented as successful real grounding or output-language
quality. Final MVP explicitly still depends on grounding, qualification and summary language.

## Repository Research

Inspected required AGENTS/PROGRESS/feature list and discovery/domain/design/architecture documents,
original grounded spec and validation record; these are a contract split, not acceptance reversal.
Concrete main paths below are relative to `app/src/main/kotlin/com/thoughts/app/`:

- `ai/answering/LlmAskAnswerGenerator.kt`: preflight question budget; one HybridRetriever search;
  batched current note/chunk validation; inclusive floor, chunk/note caps; prompt; empty bypass; events.
- `ai/prompting/AskPrompt.kt`: `ask-v1`, JSON escaping, fixed EN/ES system instructions/refusal literals,
  whole-render estimate, greedy whole-chunk retention, app-owned source grouping, temperature0.
- `domain/ai/AskAnswer.kt`: AskRequest, Completed sources, typed failures, immutable AskSource values.
- `ai/inference/LiteRtLmEngine.kt`: cached pinned CPU engine, new Conversation per request, max output,
  owner thread and observer calls at actual native boundary; existing adapter must stay in ai layer.
- `ai/di/InferenceModule.kt`, `feature/ai/AiEntryPoint.kt`, `Navigation.kt`: production binding and
  nullable explicit debug generator override; feature/UI consumes domain ports only.
- `feature/askai/AskAiViewModel.kt`, `AskAiUiState.kt`, `ui/askai/{AskAiRoute,AskAiScreen}.kt`:
  retained execution, frozen language, sources, open validation, source-unavailable and reset behavior.
- `app/src/debug/.../ai/inference/NativeLlmTestObserver.kt` contains callback state; matching release
  file contains only no-op API. `androidTest/.../ai/RealGroundedAnswerDeviceTest.kt` owns the opt-in
  synthetic boundary capture and setup-preservation mode; exploratory protocol probes were removed.
- JVM `ai/prompting/AskPromptTest`, `ai/answering/AskAnswerPersistenceTest`, Ask ViewModel tests;
  debug Ask host, instrumented Ask/navigation suite and screenshot previews/references already exist.

Existing evidence: 440 JVM, 56 default-device and 53 screenshot results green; lint0 errors/6 existing
warnings. Later native hook/opt-in test edits changed source hash from367 to370 files; do not cite367
as the current revision. Native debug/test/release packaging was verified; final physical quality
still fails. Exact raw paths, successful builds and failed instrumentation are in PROGRESS Sessions046/047.

## Technical Approach

1. Treat current code as inherited implementation requiring scoped review, not a reason to rebuild
   it or automatically mark passing. Set this feature in_progress only when implementer starts review.
2. Verify source revalidation against active CHUNKED/INDEXED notes, current chunk version, matching
   note/chunk ids, text/ordinal/offset/body substring/hash and finite thresholded score; preserve
   hybrid ranking weights and caps. Freeze ids/title/text used for the actual request.
3. Verify full JSON-escaped request budget independently of retrieval's context estimate. Retained
   chunk order/grouped sources must exactly match the final prompt, not all pre-budget candidates.
4. Preserve strict context-only/fixed-language instructions and exact empty-context bypass. A model
   can still hallucinate or falsely refuse with nonempty context; do not add heuristic fact detection,
   fixture-specific answers or post-processing that hides the known failures to pass this engineering slice.
5. Verify one fresh native conversation, bounded stream and typed failure mapping. Cancellation
   propagates and native owner cleans up; no user content persistence/network/result/job writes.
   Existing lexical manifest marker remains allowed. Leave model/configuration pins unchanged.
6. Review source-open coroutine/execution invalidation, no navigation on late callbacks, collapsed
   state semantics, narrow/large-font controls and exit/recreation behavior against accepted UI rules.
7. Assess diagnostic cleanup: retain useful actual-boundary opt-in capture and unchanged semantic gate;
   remove exploratory protocol matrix or isolate it clearly behind explicit opt-in, with no accidental
   default run/content persistence. No ignored generated schema/toolchain artifacts in the commit.
8. Update docs/evidence to identify pipeline acceptance separately from blocked semantic product gates.
   Independent validator must review both mechanical code and native-observer release/privacy isolation.

## Expected File Changes

- Review/finish existing Ask generator/prompt/domain/DI/navigation/UI strings and tests, with narrow
  fixes only when evidence reveals a concrete mechanical defect; do not rewrite healthy implementation.
- Possibly clean `androidTest/.../ai/RealGroundedAnswerDeviceTest.kt` diagnostic-only sections or
  add focused observer tests; keep real semantic fixture assertions intact and opt-in.
- Review debug/release NativeLlmTestObserver plus LiteRtLmEngine packaging/privacy boundaries.
- `feature_list.json`, `PROGRESS.md`, architecture/domain/technical/risks docs and this spec:
  record accurate state, current revision/evidence and independent handoff.
- Inspect generated `app/objectbox-models/default.json` line-ending noise and untracked
  `gradle/gradle-daemon-jvm.properties` machine-toolchain25 file; exclude/restore only after confirming
  generated/nonsemantic origin. Move toolchain file to host Temp rather than commit or delete user work.

## Visual Design Impact

Existing DESIGN.md Ask screen only: All notes, On-device, question/draft bubbles, Sources disclosure,
source-unavailable, refusal and error states. Preserve root inset/keyboard ownership, 48dp actions,
semantic expanded state and 320dp/1.3x/2x support. No new design asset or semantic-quality badge.
Sources represent context, so copy must not claim machine-verified factual citations.

## Durable Documentation Impact

- `ARCHITECTURE.md`, domain/technical docs: distinguish implemented pipeline from semantic qualification.
- `docs/risks-and-open-questions.md`: preserve real failures and residual model/prompt limits.
- `docs/build-brief.md`, AGENTS and PROGRESS: authorized dependency split and explicit final gates;
  no global redefinition of passing/accepted. Current harness changes already record this decision.
- `CONSTRAINTS.md`: not needed; no new repository-wide constraints file. `init.sh`: unchanged.
- Original grounded spec/validation: preserve historical content; append split clarification only.

## Implementation Tasks

1. [x] Review inherited source and evidence; move generated toolchain file and inspect schema noise safely.
2. [x] Audit deterministic pipeline, native invocation wiring, source/language/lifecycle and observer security.
3. [x] Fix only concrete pipeline defects; isolate/remove exploratory diagnostics without weakening real gates.
4. [x] Run affected focused checks and document current fingerprint/reuse rationale; visually review changed PNGs.
5. [x] Update engineering feature evidence to passing only if required checks pass, keeping semantic BLOCK.
6. [x] Hand off to independent validator; parent persists accepted and commits only after its accept.

## Verification Plan

Every Gradle call uses `timeout 600 bash scripts/gw.sh <tasks> > <log> 2>&1`, then inspect tail/raw results.
Startup gate already passed and never starts a long-running server; if removing toolchain criteria
changes startup behavior, rerun standard init baseline with explicit timeout and capture the result.

- Inspect existing raw JVM prompt/persistence/ViewModel evidence; rerun `:app:testDebugUnitTest` when
  source/test fixes invalidate it. Cover full budget/escaping, no-generation empty bypass, source
  revalidation/mapping/read-only behavior, EN-ES-EN request snapshots, cancellation/late emissions/opening.
- Inspect 56-test instrumented evidence, including nine Ask/nine navigation cases, and 53 screenshot
  comparisons. Rerun only affected missing/stale checks: `:app:connectedDebugAndroidTest` serially on an
  exclusively assigned emulator/device, `:app:testDebugScreenshotTestDefaultTestSuite`, `:app:lintDebug`.
  The instrumented suite is this repository's persistent UI E2E harness. Do not launch a new harness.
- Never use the standard connected Gradle task on the authorized preservation phone: it may uninstall.
  Phone7ab30a4b authorization covers install-r/direct instrumentation and notes-only purge, preserving
  models, metadata/license, tags and other app data. Reconfirm availability; do not assume serial ownership.
- Inspect actual physical native artifacts under host Temp `thoughts-grounded-evidence/physical-...`,
  including baseline and final boundary jsonl; verify correct system/context/question/language/thread,
  no initial turns/tools and pinned sampler/output configuration. Native output failure remains a failure
  of semantic acceptance, but does not invalidate correct invocation shape. Do not rerun semantic tuning.
- If observation/adapter source changes, compile affected debug/test/release packaging (`:app:assembleDebug`,
  `:app:assembleDebugAndroidTest`, `:app:assembleRelease`) as necessary and verify release has no callback
  or content-capture state. Debug observer must be disabled by default and cleared in test teardown.
- Preserve `RealGroundedAnswerDeviceTest` supported Friday/viernes/source and absent-count assertions.
  Do not make its opt-in semantic failure green by skipping, changing facts, disabling assertions, or
  replacing native output with fake text. It remains a gate for original grounding/qualification.
- Check `git diff --check`, schema/pin/dependency/manifest/init guards, layer imports and privacy.
  Do not rerun broad unaffected tests or separate assemble after tasks already compile the needed variant.

## Evidence And Validator Checklist

Capture base+working state, fresh canonical app/src hash, raw logs/XML/counts/skips, screenshot review,
exact native-boundary artifact hashes/device/model/config and why prior results are reusable. No
user note/question logging. Historical synthetic outputs are diagnostic evidence, not product telemetry.

- [ ] Real composition and deterministic scenarios pass; no fixture-specific production patch.
- [ ] Source snapshots/navigation and frozen request language retain lifecycle/accessibility rules.
- [ ] Actual native invocation shape verified; debug/release privacy and cleanup reviewed independently.
- [ ] Known semantic failures and original BLOCK preserved; no claim that retrieval score proves support.
- [ ] Save/Offline wait on this feature accepted; final still requires original grounding and qualification.
- [ ] Generated artifacts excluded, fresh raw evidence recorded, no unapproved model/schema/dependency changes.
- [ ] Original accepted records preserved; implementer reports passing only, parent owns acceptance/commit.

## Implementer Outcome (2026-11-17)

Engineering passing only, issue #40, independent validator next. Added per-source-open invalidation
for competing non-cooperative reads and its regression; removed exploratory matrix/direct-engine
entrypoint while preserving semantic assertions and actual native capture. Generated toolchain25
criteria moved to host Temp; standard init without it passed10s. Fresh441 JVM, lint0 errors/6 existing
warnings and focused2 source-open E2E pass. Async Back test now waits for actual Ask destination
before unchanged reset assertions; failed attempt retained. Prior unaffected56/default-device and53
screenshot evidence reused explicitly. All19 accepted records unchanged;30-node DAG acyclic and final
semantic gates remain. Full evidence/paths/native artifact hashes in Session049 and feature entry.
Final 369-file app/src fingerprint `61e59c49f54e5b4039c627c27dde5ca580f549e12079c5471ac58c9772d73c62`. No model/prompt change or semantic acceptance.
