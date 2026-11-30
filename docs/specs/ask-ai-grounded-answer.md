# Feature Implementation Spec: Answer questions from retrieved notes

## Source Feature

- `id`: `ask-ai-grounded-answer`; `area`: `ask-ai`; source: `feature_list.json`.
- Status at planning: `not_started`.
- Dependencies: `hybrid-ranking` and `ask-ai-chat-ui`, both `accepted`.
- Planned on 2026-11-16 at `main @ 1a3eae61a4f4f167cdea75757d882cf456580452`, issue #39.
- Worktree: `../my_thoughts-worktrees/ask-ai-grounded-answer`, branch `feature/ask-ai-grounded-answer`.
- Parent startup baseline passed: `timeout 600 bash ./init.sh`, exit 0, BUILD SUCCESSFUL in 19s;
  raw log `C:/Users/JP/AppData/Local/Temp/thoughts-grounded-baseline.log`.

## Goal

Replace production's unavailable answering seam with on-device hybrid retrieval and a strict,
bounded context-only generation request. Stream the answer into the existing ephemeral exchange,
and expose trustworthy app-owned source snapshots on demand. Refuse when no usable context exists.

## Non-Goals

- Saving/editing an answer as a Generated Note, persisted jobs/results/provenance or session history.
- Follow-ups, conversational memory, new models/dependencies, retrieval algorithm changes or tuning.
- Summary-language repairs, diagnostics, exhaustive benchmarks, accounts, network AI or schema changes.
- Claiming semantic grounding is mathematically guaranteed by the retrieval score or prompt.

## Job Story

When I ask about my private library, I want an answer limited to my notes and inspectable source
notes, so I can judge whether the answer is supported without sending my content elsewhere.

## Users And Permissions

- Single local user; existing model/setup gates apply. No new permissions, roles or external calls.
- Every answer remains a memory-only draft; this feature never writes notes, jobs, results or sources.
- The existing lexical manifest marker is the only already-authorized retrieval write.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md`: existing engine reuse, fresh conversations, single executor,
  cancellation and no native inference on main. Preserve repository pins and adapter over examples.
- `.agents/skills/navigation-3/SKILL.md`: existing typed `NoteEditor` route, entry-scoped ViewModels,
  exit cleanup and configuration retention. No migration or new navigation library is needed.
- Planner used `.agents/skills/feature-spec/SKILL.md`; implementer/validator load the two area skills.

## Acceptance Scenarios

### 1. Supported grounded answer and sources

Given ready Ask AI and valid retrieved chunks supporting the question,
When the user submits,
Then retrieval runs once, the bounded request contains only the retained context and current question,
streamed deltas appear, and completion retains the exact context-source mapping in memory.
Sources start collapsed; expansion shows ranked distinct source notes with title snapshots and excerpts.
Opening an available source uses its real note id and the existing editor; returning finds a cleared Ask session.

### 2. No usable context

Given empty retrieval, all invalid/stale/deleted chunks, or no chunk that fits the rendered request,
When the question is executed,
Then complete with exactly `The notes do not contain enough information to answer this question.`
for English or `Las notas no contienen información suficiente para responder a esta pregunta.` for Spanish,
with zero LLM calls and no source disclosure control. This is an answered refusal, not an engine error.

### 3. Related context does not contain the requested fact

Given a launch note with a review day but no attendee count,
When asked how many attendees will attend that launch review,
Then the strict prompt requires the same localized insufficient-information response rather than inference.
A relevance score is not an answerability check: this nonempty-context path may call the LLM.
Test it separately from the deterministic empty-context bypass; never claim the floor proves support.

### 4. Language and session lifecycle

Given a running English execution or English completed draft,
When the UI changes to Spanish,
Then its question, request, answer and source snapshots keep their original execution state.
A new execution captures Spanish; a later English execution captures English again, without prior turns.
Stop, clear, replacement, explicit navigation exit and late emissions retain accepted cleanup behavior,
including clearing sources/expanded state; configuration recreation retains the current exchange.

### 5. Source changes and failures

Given sources that are missing/deleted or changed after retrieval,
When assembling context,
Then invalid chunks are excluded, not silently replaced with unrelated current text.
Given a source deleted after completion,
When opening it,
Then show localized source-unavailable feedback without creating a blank editor or new note.
A title/excerpt snapshot never silently changes the completed answer; an available edited source opens its current note.
Retrieval/model failures show localized failure feedback and discard partial answer/sources; cancellation propagates.

### 6. Bounded input and untrusted note instructions

Given long questions/titles/chunks or a note containing instructions to ignore grounding,
When building a request,
Then system and user instructions, question, delimiters and output reserve all count toward the budget.
Never truncate the question or send an oversized request. If even an empty-context request cannot fit,
fail with clear localized request-too-long feedback (no LLM), rather than reporting absent library facts.
Treat note/question text as untrusted data; instructions in notes cannot authorize tools or external actions.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `docs/build-brief.md`,
  `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `DESIGN.md`,
  `ARCHITECTURE.md`: scope, accepted history, budgets and unresolved model-quality risks.
- `domain/ai/AskAnswer.kt`, `feature/askai/AskAiViewModel.kt`, `AskAiUiState.kt`,
  `ui/askai/AskAiRoute.kt`, `AskAiScreen.kt`: existing single exchange, 50ms coalescing, frozen language.
- `Navigation.kt`, `feature/ai/AiEntryPoint.kt`, `ai/di/InferenceModule.kt`: root currently defaults to
  `UnavailableAskAnswerGenerator`; DI exposes hybrid retrieval but no grounded generator.
- `domain/retrieval/HybridRetrieval.kt`, `domain/repository/NoteRepository.kt`, `ChunkRepository.kt`:
  bounded context and batched current-source reads; notes may be soft-deleted.
- `domain/inference/LanguageModelEngine.kt`, `ai/inference/LiteRtLmEngine.kt`,
  `ai/prompting/SummaryPrompt.kt`, `ai/summarization/LlmSummaryGenerator.kt`: model port, fresh native
  conversation per request, existing CPU owner, character estimator and 2,048-token context precedent.
- `androidTest/.../ai/RetrievalFixtures.kt`, `debug/.../askai/AskTestActivity.kt`,
  `screenshotTest/.../ui/AskAiScreenshotTest.kt`: agreed six-note EN/ES fixture and reusable test seams.
- Paths above are relative to `app/src/main/kotlin/com/thoughts/app/` unless a source set is explicit.

### Existing Patterns And Gaps

Hybrid ranking supplies 6 chunks by default, maximum 8, at most 3 per note, inclusive floor 0.4 and
1,336 estimated context tokens. Keep its weights/normalization intact. Its estimate excludes the
actual question and full rendered instructions; assembly must independently enforce the final budget.
The production UI has no source metadata or source actions yet. Source labels must come from retained
application context, never from parsing arbitrary model-provided note ids/titles as trusted navigation.
There is no implemented strict Ask prompt to reuse: discovery specifies its behavior; create versioned `ask-v1`.

## Technical Approach

1. Extend the domain Ask completion contract with immutable source snapshots and explicit refusal metadata
   if useful; add a small source value type containing note id, title snapshot, chunk ids/excerpts and rank.
   Preserve compatibility with existing fake streams through default arguments where appropriate.
2. Add `ai/answering/LlmAskAnswerGenerator.kt` implementing the existing domain generator port, using
   `HybridRetriever`, `NoteRepository`, `ChunkRepository`, and existing `LlmEngine` via Hilt.
   Emit RETRIEVING before retrieval; no Android/storage/native types cross into feature/UI.
3. Materialize an ordered request snapshot: deduplicate chunk ids; batch-read notes and chunks;
   require active notes, current chunk version/identity, matching note ids/text/ordinal/offsets and body
   substring/hash consistency. Drop invalid or stale hits; keep accepted CHUNKED/INDEXED semantics.
   Read once before the model and freeze retained text/titles/ids for this execution.
4. `ai/prompting/AskPrompt.kt` owns `ask-v1`, localized refusal literals, context rendering and budgeting.
   Use fixed language names derived from supported `en`/`es`, 2,048 estimated total tokens and 512 output
   reserve, with `ceil(chars/4)` consistent with existing contracts. Guard the actual complete rendered
   system+user+output estimate before any model call. Skip whole lower-ranked chunks that cannot fit,
   preserving rank and exact source mapping; do not truncate questions or invent summarized evidence.
5. System instructions require only supplied facts, no outside knowledge/invented relationships,
   response in the execution language, and exact refusal when the requested fact is absent. Delimit and
   label context (note id, chunk id, title) separately from question and instructions. Escape delimiters
   in untrusted fields or use a serialization that cannot impersonate context boundaries.
6. Empty usable context returns app-owned refusal without calling the engine. Nonempty context makes
   one fresh engine request, emits GENERATING and deltas, then completion with final text and sources.
   Reject blank output, bound output, map typed unavailable/failures, and propagate cancellation.
   The model may refuse on non-answering context; normalize an exact refusal to no claimed supporting sources.
   Other sources mean supplied context sources, not an assertion that every generated sentence was verified.
7. Bind/expose generator through `InferenceModule`/`AiEntryPoint`; root nullable test override falls back
   to the production generator, matching the existing summary pattern. Keep debug fakes debug-only.
8. Extend UI state with completed sources, collapsed expansion and source-open feedback. Publish sources
   only on completion; clear all metadata on stop/error/clear/new execution. Opening checks current
   active-note existence through a domain repository before invoking root `NoteEditor(id)` navigation.
   Invalidate late open/check results when the exchange is cleared. Navigation uses the existing exit hook.

## Expected File Changes

- Modify `domain/ai/AskAnswer.kt`; create source value type there or in a focused sibling file.
- Create `ai/answering/LlmAskAnswerGenerator.kt` and `ai/prompting/AskPrompt.kt`.
- Modify `ai/di/InferenceModule.kt`, `feature/ai/AiEntryPoint.kt`, `Navigation.kt`.
- Modify `feature/askai/{AskAiViewModel,AskAiUiState}.kt`, `ui/askai/{AskAiRoute,AskAiScreen}.kt`.
- Modify `app/src/main/res/values/strings.xml` and `values-es/strings.xml` for sources/error labels.
- Extend JVM Ask ViewModel tests; add prompt/generator and real-store snapshot integration tests.
- Extend debug Ask host and instrumented Ask/navigation tests; add opt-in real grounded-answer device test.
- Extend screenshot previews/references for collapsed/expanded/unavailable/insufficient and narrow/dark states.

## Visual Design Impact

UI involved: yes, existing `DESIGN.md` Ask flow. Keep All notes scope, On-device chip, bubbles,
composer/Stop and root inset ownership. Add a collapsed Sources count action below a completed answer,
then an accessible list of source titles/excerpts; unavailable feedback is textual, not color-only.
Use 48dp actions and semantic expanded/collapsed state; support 320dp and 1.3x/2x font scales.
No new design artifact, chat-history control, save button or rich Markdown renderer is required.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update production answering composition, domain stream metadata and source navigation.
- `docs/domain-model.md` and `docs/technical-discovery.md`: update as-built Ask context/refusal/snapshot rules.
- `docs/risks-and-open-questions.md`: retain score-versus-answerability, prompt-injection/model fidelity and
  physical bilingual acceptance limitations; record actual real-model findings without unsupported claims.
- `CONSTRAINTS.md`: not needed; no new independent repository-wide constraints file.
- `AGENTS.md` and `init.sh`: no change; workflow and non-blocking startup gate stay intact.
- `feature_list.json`, `PROGRESS.md`: update selected feature state, fresh raw evidence and next handoff.

## Implementation Plan And Tasks

1. [x] Establish domain sources and pure strict prompt/refusal/budget tests.
2. [x] Implement validated context snapshots and generator using fake retrieval/engine plus real-store tests.
3. [x] Wire production DI; preserve injectable debug seam and existing lifecycle/language behavior.
4. [x] Add collapsed sources, expansion/open/unavailable actions and localized errors; exercise navigation.
5. [ ] Run focused and regression verification, inspect new references, update durable docs/evidence.
6. [ ] Hand off `passing` to independent validator; do not commit, publish, or mark accepted as implementer.

## Verification Plan

- Every Gradle call uses `timeout 600 bash scripts/gw.sh ...`, log redirection and tail inspection.
- JVM gate: `:app:testDebugUnitTest`; include exact prompt snapshots/bounds/escaping, default empty
  bypass with zero engine calls, invalid/stale/deleted sources, deterministic rank/note mapping, multiple
  chunks per note, related-but-nonanswering prompt path, overlong question, empty/failed streams and cancellation.
- ViewModel tests cover source publication/reset, late producer/open results, EN-ES-EN execution snapshots
  through the real generator's captured requests, refusal stability and no previous question contamination.
- Integration: actual temporary ObjectBox store proves source revalidation and that answering writes no
  notes/jobs/results/sources (existing lexical manifest updates are allowed). No test downloads models.
- Device gate: `:app:connectedDebugAndroidTest`, serially on an available exclusively assigned
  `ANDROID_SERIAL`; update `AskAiTest` and navigation coverage for collapse/expand/open/Back, unavailable
  source, Stop/clear, recreation, and current-language requests. This is the existing persistent UI E2E harness.
- `:app:lintDebug` and `:app:testDebugScreenshotTestDefaultTestSuite`; update references only intentionally
  with `:app:updateDebugScreenshotTestDefaultTestSuite`, visually inspect changed light/dark/narrow PNGs.
- Add opt-in `RealGroundedAnswerDeviceTest` using installed pinned embedding and language packs and the
  existing agreed six-note fixture. EN launch review => Friday / Launch plan; ES => viernes / Plan de
  lanzamiento. Include empty-library bypass and related-but-no-answer launch attendee-count questions in
  both languages, checking refusal and no invented count; inspect actual output privately, log only counts,
  fact/refusal booleans, versions and timings. Default run must skip before model access.
- Run that real-model gate when models/device can be provisioned; never present skipped fake coverage as
  real bilingual quality. Record a concrete blocker if it cannot run or real grounding/refusal fails.
  Final complete-MVP physical-phone airplane-mode review stays in `mvp-offline-acceptance`.
- Do not rerun `assembleDebug` separately after tests compile the changed debug variant. Check
  `git diff --check`, unchanged ObjectBox schema/pins/manifests/dependencies and layer/privacy boundaries.

## Evidence To Capture

Record base plus working-tree state, canonical app/src SHA256, full command/exit status, raw log/XML paths,
test counts/skips, inspected reference PNGs, actual device/Android/model versions for real runs, expected
facts/source ids/refusal assertions and unresolved risks. Never persist user note bodies or questions in logs.
Parent records independent acceptance and creates the local Conventional Commit after validator accept.

## Validator Checklist

- [ ] Scope excludes saving, conversation history, schema/dependency/pin changes and retrieval retuning.
- [ ] Production reaches hybrid retrieval and real engine; fakes are confined to explicit test seams.
- [ ] Full rendered request fits; empty context never calls LLM; floor is not called proof of answerability.
- [ ] Prompt requires refusal for non-answering context; actual bilingual fixture evidence is reviewed honestly.
- [ ] Sources correspond exactly to retained context, remain snapshots, expand accessibly and open safely.
- [ ] Stop/error/clear/navigation/new execution discard sources/partials; language snapshot remains fixed.
- [ ] Raw evidence is fresh and sufficient; no unnecessary broad rerun when evidence is unchanged.
- [ ] Durable docs and selected feature evidence are accurate; no artificial acceptance or hidden blocker.

## Implementer Findings (2026-11-17)

Mechanical implementation/checks are complete, but mandatory real quality is **blocked**, not passing.
Final native runs refuse supported Friday/viernes facts and transfer two-demo counts to absent attendee
counts. Initial prompt plus two scoped strict-prompt repairs were tested; no acceptance criterion,
model, retrieval weight or source was weakened. Full exact evidence/commands are in Session046.

Private synthetic request reconstruction beside native generation confirms correct retained note/chunk,
question and execution language with budgets735/749/740/753<=2048 including512 output reserve.
It uses the same production generator and real retrieval/storage with a recorder engine immediately
before real generation; it is not an interception of the native call. Native assertions remain solely
on the separate DI-bound real generator and still fail. This finding does not establish model-capacity
or caching as root cause. Independent validator must audit concrete pipeline/prompt repair versus
unresolved real quality. Saving and final physical acceptance remain successors; no commit/publish.

## Validator Repair Extension (2026-11-17)

Observe actual native-boundary ConversationConfig and sendMessageAsync arguments through a debug-only
observer; release has only a no-op and no callback/content storage. The opt-in synthetic test installs
and clears the observer, retaining private fixture-only artifacts for independent review. Compare
actual system/context/sampler/language with reconstructed snapshots before diagnosing quality.
The owner authorizes phone7ab30a4b and deleting/recreating notes. Direct instrumented runs must preserve
downloaded model files/metadata, license and tags: install-r compatible APKs, no uninstall/pm-clear or
standard connected task on the phone, notes-only purge and restore prior manifest after fixture work.
Acceptance facts/refusals, model pins and retrieval remain unchanged; evidence-based prompt/runtime
repair is allowed. Physical comparison supplements the existing emulator evidence.

### Evidence-based response protocol repair

Controlled native probes show inline instructions/quoted source rendering remove unsupported attendee
counts, while a long literal refusal is copied or appended to supported answers. Probe a short typed
model response: whole `NO_ANSWER`, or `ANSWER: <content>`. App renders canonical localized refusal for
the former; only the latter payload can stream. This is the same single generation deciding its
existing missing-fact outcome, not a new classifier, heuristic fact detector or changed acceptance.
Use exact whole-output/prefix parsing, never substring deletion. `ANSWER: NO_ANSWER` preserves literal
supported content. Buffer split control prefixes, discard invalid envelopes, and test prefix splits,
cancellation, source removal on refusal and preserved marker words inside supported text.

### Repair outcome

The actual native-boundary observer confirms context, language, fresh turns and sampler configuration
on the authorized physical phone. Controlled short/typed and generic few-shot protocols did not meet
semantic acceptance; no protocol change was adopted. Alternate weekdays work, while absent artists
are invented from easel counts and Spanish mixes English. Feature remains blocked. The fixed examples
and alternate contexts exist only in opt-in diagnostic code, never production prompts. Session047
records artifacts, exact device/data preservation and independent-review handoff. No model swap or
feature dependency/acceptance split was implemented; those remain owner decisions.

## Owner-authorized contract split (2026-11-17)

The owner authorized extracting engineering integration as `ask-ai-answer-pipeline`, whose contract
is `docs/specs/ask-ai-answer-pipeline.md`. This original spec and its real-output failure evidence
remain historical and binding for semantic acceptance; no failed fact/refusal/language assertion is
waived. The original feature remains `blocked`, now depending on accepted pipeline and
`generation-model-qualification` as well as its original prerequisites. Revalidate real supported
facts, source support, absent-fact refusal and output language after qualification. The earlier
prohibition on successor work is superseded only for independently scoped engineering features;
it does not authorize semantic acceptance or overwrite the independent BLOCK record.

## Pending revalidation clarification (2026-11-20)

Historical blocked evidence and accepted engineering slices above remain unchanged. Future semantic revalidation uses owner-selected Gemma4 E2B after generation-model-qualification and app-language-and-ai-guidance are accepted. Required EN/ES cases align source notes, question and output language; all notes remain retrievable, with visible cross-language limitations. Do not certify translation/cross-language retrieval or waive contextual refusal/source accuracy. Requests use the explicit app-language setting; this clarification does not accept the feature.
