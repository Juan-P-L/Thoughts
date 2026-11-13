# Feature Implementation Spec: Preserve Summary Sections per Source

## Source Feature

- `id`: `summary-source-sections`; `area`: `ai-actions`.
- `depends_on`: `summarize-selection` (accepted).
- `status`: `not_started` at planning; source `feature_list.json`.
- Base: `64c32e87f28403dc25ed86f4fd712ec048a6811c`; discovery 2026-11-12.

## Goal

Every multi-note summary has a separate, identifiable section per retained source,
in input order, whether the notes are related or unrelated. Short and long selections
must preserve source identity without rejecting unrelated topics or inventing a
relationship. Retain streaming, editing, save/provenance, cancellation and failure behavior.

## Non-Goals

- Do not implement `summary-language-per-execution`, Ask AI, retrieval, new presets,
  topic classifiers, model changes, schema changes or new AI capabilities.
- No runtime/dependency/download/permission changes or new model provisioning.
- Do not promise that source isolation eliminates all model hallucinations or that
  fake-engine results validate real model semantic quality.
- No source-count restriction, silent truncation of sources, exhaustive benchmarks,
  or new UI workflow. Existing valid repeated output remains acceptable.

## Job Story

When I summarize several notes, I want to recognize what came from each note,
even when their topics differ, so I can review and save a faithful draft.

## Users And Permissions

One local device owner; existing model setup and offline-only inference stay intact.
Only user-reviewed output becomes a Generated Note. No additional permissions.

## Acceptance Scenarios

### 1. Related and unrelated short notes

Given two or more non-blank retained source snapshots, when summarization completes,
then each has one app-owned section in the same order, containing only a summary
generated from that source. Related topics use the same format as unrelated ones.
No model call receives text or intermediate output from two source notes.

### 2. Long and mixed-length notes

Given short and oversized source notes together, when a note exceeds input budget,
then map and reduce passes operate only on segments/partials of that note.
Final per-note output is appended under its section; there is no cross-source synthesis.
All engine requests remain within the existing estimated context/output budgets.
A failure or cancellation never yields Completed for an incomplete source set.

### 3. Titles and source identity

Given blank, duplicate, multiline or Markdown-sensitive titles, then section labels
remain valid Markdown, use deterministic input ordinals to disambiguate sources,
and cannot inject an extra source-level heading. Blank titles have a deterministic
fallback. Preserve original titles/ids in provenance, independent of display escaping.
Bound title rendering inside model prompts without dropping source body segments.
One retained note may keep the existing single-note summary presentation.

### 4. Draft, persistence and interruption

Given a sectioned completed result, when edited and saved, then the exact accepted
Markdown is stored through the existing Generated Note transaction with every retained
source in rank order. Discard/back/Stop save nothing. A failure on a later source
clears the partial draft through the existing failure flow; no earlier source-only
result is advertised as complete. Cancellation prevents subsequent engine requests.

### 5. Existing input and language contracts

Missing/deleted/blank-source filtering remains owned by the prompt session; an empty
usable selection starts no generation. The generator defensively handles blank input.
The current request language is propagated to every pass, without modifying how the
ViewModel captures language or Retry semantics in this feature.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md`: preserve the existing single-owner runtime,
  background loading, per-request conversation lifecycle and external model files.
  Do not reopen pinned model/dependency choices or install/provision models.
- `.agents/skills/testing-setup/SKILL.md`: use existing JVM/Compose/screenshot suites
  and domain-engine fakes. No new testing frameworks or infrastructure reports.
- Role skill `feature-spec` produced this contract; implementation/validation use
  their corresponding role skills and load the two area skills above.

## Repository Research

### Files Inspected

All Kotlin paths below are under `app/src/<sourceSet>/kotlin/com/thoughts/app/`.

- main `ai/prompting/SummaryPrompt.kt`: v1 templates, 2,048-token context, 512 output,
  200 prompt reserve, 1,100 map input/160 output, character estimator and segmentation.
- main `ai/summarization/LlmSummaryGenerator.kt`: shared-note packing, string-only
  reduce partials, streamed final synthesis, metrics, cancellation/failure mapping.
- main `domain/ai/SelectionSummary.kt`: request snapshots, events and duplicated
  domain prompt-version constant stamped on jobs by the prompt ViewModel.
- main `domain/inference/LanguageModelEngine.kt`: fakeable streaming engine request.
- main `feature/transform/TransformPromptViewModel.kt`: source snapshot/filtering,
  partial buffer, completed edit/save, failure clearing, job state and provenance.
- test `ai/prompting/SummaryPromptTest.kt`, `ai/summarization/LlmSummaryGeneratorTest.kt`:
  current budget, prompt, map/reduce, streaming, failure and cancellation coverage.
- test `data/GeneratedNotePersistenceTest.kt`: real ObjectBox transactional save,
  rank-ordered title/excerpt snapshots, reopen and reindex scheduling.
- androidTest `transform/RealSummaryDeviceTest.kt`: explicit opt-in, existing pinned
  file required, no download; current non-blank result test is not semantic QA.
- debug `transform/SummaryTestActivity.kt`: recreation-safe fake generator used by
  existing instrumented navigation/selection flows; release excludes this test host.
- `docs/build-brief.md`, domain/technical/risk guidance and `DESIGN.md`: per-source
  contract, offline/draft/accessibility rules and final physical acceptance gate.

### Gaps And Existing Patterns

Shared model inputs and unlabelled partial strings currently erase source boundaries.
Prompt wording alone cannot provide structural identity. Retain domain/UI/AI package
boundaries and existing stateless result screen; no storage model change is necessary.

## Technical Approach

1. Process retained sources sequentially and independently. A short source uses one
   bounded prompt; an oversized source is segmented, mapped and reduced within itself.
   Never put distinct sources in the same model request, including final reduction.
2. Own source-level Markdown headings in application code for multi-source output.
   Use input ordinals plus normalized/escaped source titles; source identity is not
   inferred from model-generated headings or topic relationships. Ensure model body
   headings cannot masquerade as additional app-owned source headings in final output.
   Keep formatting logic small, deterministic and testable rather than adding a parser.
3. Stream each source's final body under its app-owned heading and separator; map/reduce
   intermediate text remains hidden. Completed Markdown must match the full streamed
   result after documented whitespace/heading normalization. Do not complete per source.
4. Keep existing per-request output/context constants; account for rendered instructions
   and bounded titles. If a bounded reduce cannot produce a final input that fits,
   fail the whole job explicitly rather than send oversized input or omit partials.
5. Measure first-token latency from generation start to first actual model text, not
   a synthetic app heading. Record one overall metrics event on successful completion;
   source count counts retained sources, mapSteps covers all per-source intermediate calls.
6. Bump both template-version constants together (e.g. `summary-v2`) and test equality.
   Update prompts to summarize only the current note's supported facts, without invented
   connections or a model-owned source label. Preserve the request's supplied language.
7. Sequential source calls increase latency and aggregate output roughly with source
   count; retain streaming/Stop and existing per-request caps. Do not add an arbitrary
   source-count cap or a global output truncation that removes later sources.

## Expected File Changes

- Modify `SummaryPrompt.kt`, `LlmSummaryGenerator.kt`, domain prompt version/comments.
- Extend prompt/generator tests and add a small bilingual fixture helper in test sources
  with expected source facts; update affected prompt-session/persistence version assertions.
- Add/adjust focused device save/provenance coverage using existing fake host; use
  controlled per-source fake output for UI only, not as evidence of real generation quality.
- Update representative sectioned completed/editable previews and their screenshot
  references if visible fixture output changes; keep narrow/dark/large-font coverage.
- Optionally extend the existing opt-in real-model test for section/fact inspection;
  never make default test runs load/download a model or provision a new model.
- Update selected feature/progress/spec evidence and narrowly stale as-built docs.

## Visual Design Impact

Existing result screen and Markdown renderer show source headings; no new controls.
Use DESIGN.md typography, source context and accessibility. Inspect completed multi-source,
dark and 320 dp/large-font output. No new design assets or palette/layout redesign.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update source-isolated generator and streaming/budget boundaries.
- Domain/technical/risk docs: replace v1 combined-selection as-built statements with
  this implementation; retain unresolved language issue and physical semantic QA.
- `DESIGN.md`: only update stale as-built formatting wording if needed.
- `AGENTS.md` and `init.sh`: no change; startup/workflow rules are unchanged.
- `CONSTRAINTS.md`: no new file expected; source isolation belongs in architecture/spec.

## Implementation Plan And Tasks

- [x] Confirm startup baseline and mark only this feature in progress.
- [x] Implement source-isolated short/long generation and safe deterministic headings.
- [x] Version templates consistently; preserve errors, cancellation, metrics and language input.
- [x] Add bilingual structural/isolation, budget, failure/cancel and persistence regressions.
- [x] Refresh representative previews/device assertions and run focused verification.
- [x] Update as-built docs and raw evidence; leave passing for independent validation.

## Verification Plan

- Startup: `timeout 600 ./init.sh` once; root already reports baseline passed in18s
  on base64c32e8. It remains a non-blocking build gate, not a service.
- JVM: `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest`.
  Cover two related/two unrelated sources in EN and ES, mixed short/oversized notes,
  duplicate/blank/newline/Markdown titles, exact streamed/completed consistency,
  no cross-source input at any pass, bounded reduce/failure, no later calls after
  cancellation, retained-source provenance and prompt-version equality.
- Existing persistent UI/E2E: serialized `:app:connectedDebugAndroidTest` on a discovered
  available device with explicit serial where appropriate. Add/update focused
  sectioned-edit-save/discard/Stop coverage; default tests remain model-free.
- Screenshot comparison: existing `:app:testDebugScreenshotTestDefaultTestSuite`;
  regenerate affected fixtures with `:app:updateDebugScreenshotTestDefaultTestSuite`.
- Run `:app:lintDebug`; scope/schema/diff guards; no duplicate assembleDebug after tests.
  Every Gradle task goes through timeout600 + scripts/gw.sh and redirected logs.

### Bilingual Quality Evidence Boundary

Use a small explicit fixture table/helper: related EN/ES note pairs with distinct
decisions/numbers; unrelated EN/ES pairs (e.g. travel and garden); an oversized note
with facts distributed across segments. Record expected facts per source and forbidden
cross-source attribution. Fake-engine tests prove isolation, assembly and wiring,
not factual model quality. Do not assert literal generated prose or novelty.

If an already provisioned compatible device/model is available, use the existing opt-in
real generator test to inspect fixture outputs for expected facts and no invented links;
record actual observations separately from automated structural checks. Do not download
or sideload a model for this feature. If unavailable, explicitly record semantic QA as
unrun and retain real-model Spanish/English review on a compatible physical phone in
the final `mvp-offline-acceptance` gate. Feature acceptance requires implemented isolation
and structural/persistence checks; it must not claim the final model-quality gate passed.

## Evidence To Capture

Base/working-tree source fingerprint with reproducible ordering, exact commands/raw XML,
case names/counts, screenshot paths, device/API identity, unchanged schema/runtime scope,
and any real-model fixture observations or clearly recorded absence. Record source-call/
latency tradeoff without inventing numeric acceptance thresholds.

## Validator Checklist

- [x] Every retained multi-note source has ordered app-owned identity and safe headings.
- [x] No distinct sources share a single/map/reduce/final model request.
- [x] Long inputs stay bounded without losing sources/partials or hiding a failure.
- [x] Stream/completed result, cancellation, metrics and existing save/provenance are coherent.
- [x] Prompt versions match; language capture/runtime/schema remain out of scope.
- [x] Raw current evidence supports structural/UI/persistence claims; real quality is honest.
- [x] Durable docs and selected feature state are consistent; other accepted records preserved.

## Implementation Notes And Self-Verification (2026-11-13)

Selected feature is `passing`, not independently accepted. Base is
`64c32e87f28403dc25ed86f4fd712ec048a6811c` plus this working tree.
Short and long sources execute sequentially without sharing model inputs. Map/reduce
partials retain their source by construction; bounded partial output and rendered-request
checks fail the whole job rather than truncate source content or omit later sources.
Both prompt versions are `summary-v2`. Original title snapshots remain in provenance;
display headings normalize whitespace, cap titles at160characters, escape Markdown,
and prefix input ordinals. Prompt titles are capped at128characters.

`SourceSummaryMarkdown` owns source headings. A bounded-prefix state machine demotes
model ATX headings to body level, neutralizes fence/HTML/setext injection, normalizes
line endings/edge whitespace, and streams prose without waiting for a newline.
Completed Markdown equals assembled deltas. Synthetic headings do not count as first
model tokens; one metrics/completion event follows the full retained source set only.
No ViewModel locale/Retry or runtime lifecycle behavior changed.

### Structural Fixture Expectations

`SummaryFixtures` contains the following controlled outputs, exercised through fake
engine source-isolation assertions. Each source must retain only its own facts;
the other source's marker/facts must never enter its engine requests or attribution.

| Pair | First source facts | Second source facts |
| --- | --- | --- |
| Related EN | Museum09:00, ticket12euros | Train08:15, platform4 |
| Unrelated EN | Lisbon train Friday07:30 | Basil watering every2days |
| Related ES | Museo09:00, entrada12euros | Tren08:15, andén4 |
| Unrelated ES | Tren Lisboa viernes07:30 | Albahaca cada2días |

Long/mixed tests distribute source markers through segments and check every rendered
request/reduction for same-source input and bounds. Ten-source output exceeds10k
characters without aggregate truncation. Cancellation during mapping/final streaming,
later-source failure clearing the draft, bounded-reduction failure, safe duplicate/blank/
multiline titles, no-newline live deltas, exact save and unescaped provenance are covered.
These assertions establish structure/wiring, not generated semantic fidelity.

### Executed Checks And Raw Evidence

- Startup baseline: `timeout 600 ./init.sh`, passed18s44tasks;
  `/tmp/source-sections-baseline.log`.
- Unit/APK/screenshot update passed before final checks; references were regenerated
  with the implementation. Final required command, exit0 / BUILD SUCCESSFUL2m46s115tasks:
  `ANDROID_SERIAL=emulator-5554 timeout 600 bash scripts/gw.sh :app:testDebugUnitTest :app:testDebugScreenshotTestDefaultTestSuite :app:lintDebug :app:connectedDebugAndroidTest`.
  Redirected log: `/tmp/source-sections-verified.log`.
- `app/build/test-results/testDebugUnitTest/TEST-*.xml`:40suites279tests,
  zero failures/errors,1intentional RealModelPackDownload skip. Focused suites:
  LlmSummaryGeneratorTest12, SummaryPromptTest7, SourceSummaryMarkdownTest5,
  TransformPromptViewModelTest14, GeneratedNotePersistenceTest2 (real ObjectBox).
- `app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results/TEST-*.xml`:
  38tests, zero failures/errors/skips,38diffPercent0.0. Manually inspected
  SummaryPromptCompletedPreview, SummaryPromptDarkPreview and
  SummaryPromptNarrowLargeFontPreview references in
  `app/src/screenshotTestDefaultDebug/reference/com/thoughts/app/ui/TransformSelectionScreenshotTestKt/`.
- `app/build/outputs/androidTest-results/connected/debug/TEST-Thoughts_Test(AVD) - 17.xml`:
  37tests, zero failures/errors,1intentional opt-in RealSummaryDevice skip;
  TransformSelectionTest10 and AppNavigationTest9. Discovered device
  `emulator-5554`, Thoughts_Test Android17/API37; tests serialized.
- `app/build/reports/lint-results-debug.xml`:0errors4existing warnings:
  ModifierParameter, DataExtractionRules, ObsoleteSdkInt, UsableSpace.
- Earlier `/tmp/source-sections-final.log` failed only the Stop/recreation fixture's
  last expected count1 after it was expanded to2notes. One assertion repaired, then
  all required checks above rerun successfully. No production fix was needed.

Real-model semantic QA is **UNRUN**: the discovered emulator's existing models directory
is empty. No download/sideload or real model inference occurred. Physical-device
Spanish/English expected-fact/source review remains `mvp-offline-acceptance`.
No factual-quality acceptance is inferred from fake output or screenshot fixtures.

### Canonical Source Freshness

Final `app/src`:291files, SHA256
`b2682ef7e3f82805e6838f63e46062fc8692938c8ce1c457d13f5283020311d2`.
This includes the final AndroidTest count repair. Reproduce with the exact worktree
path below; normalize relative paths before ordinal sorting. Manifest lines use one
space, lowercase byte hashes, LF separators and **no trailing LF**; manifest UTF-8
has no BOM. No source/test changes followed this fingerprint or passing run.

```powershell
$sourceRoot = 'D:/Documents_main/Academico/Cursos/AntonioLeiva/AI_Expert/Thoughts_V2/my_thoughts-worktrees/summary-source-sections/app/src'
$relativePaths = [string[]]@(rg --files $sourceRoot | ForEach-Object {
  $_.Substring($sourceRoot.Length + 1).Replace('\', '/')
})
[Array]::Sort($relativePaths, [StringComparer]::Ordinal)
$manifestLines = [string[]]@($relativePaths | ForEach-Object {
  $_ + ' ' + (Get-FileHash -LiteralPath (Join-Path $sourceRoot $_) -Algorithm SHA256).Hash.ToLowerInvariant()
})
$manifest = [string]::Join("`n", $manifestLines)
[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData(
  [Text.Encoding]::UTF8.GetBytes($manifest)
)).ToLowerInvariant()
```

Architecture/domain/technical/risk docs describe this as-built behavior. Runtime,
models/dependencies/permissions/schema and all accepted feature records remain outside
this implementation's scope. Independent validator checklist above passed on 2026-11-13; see docs/validations/summary-source-sections.md.

Independent validation: ACCEPT, 7/7 checklist items pass, no blocking findings. Main orchestrator persisted accepted after the verdict. No source/test changes followed verification; real semantic QA remains unrun.
