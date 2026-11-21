# Feature Implementation Spec: Gemma4 same-language qualification

## Source Feature

- id: `generation-model-qualification`; area: quality; resume status: blocked.
- Base: `9b9a37e` (approved language-scope clarification); issue #50; inherited unaccepted working tree.
- Accepted dependencies are unchanged in feature_list.json. Only this feature is active.
- Authority: docs/build-brief.md and AGENTS approved2026-11-20 clarification, plus owner authorization to resume implementation.

## Goal

Integrate the owner-selected standard Gemma4 E2B artifact and qualify faithful same-language English and Spanish Ask/summaries on the physical phone. Required pairs are English notes/questions/output and Spanish notes/questions/output. Selection is a target, not acceptance: real outputs, final production integration and operational checks must pass.

## Non-Goals

- No further model search, Qwen/Gemma3 reruns, backend comparison, conversion or unbounded prompt tuning.
- No guaranteed translation, cross-language retrieval or mixed-language quality. These remain best effort; every note remains eligible in the product.
- No Settings language picker or persistent Ask/Transform guidance here; those belong to downstream `app-language-and-ai-guidance`.
- No automatic acceptance of original grounding/language features or final physical MVP gate.
- No product model picker, new cloud inference, model weights in Git or overwrite of model-packs-v1.

## Job Story / Users And Permissions

When my notes and question use the selected language, I want supported answers, honest refusal and faithful per-source summaries, so I can trust the on-device workflow.
The sole owner authorizes this resumed implementation/testing flow. Reuse verified host model cache. Current run has no push/PR or external model-release publication permission. A stable immutable official artifact URL can avoid new hosting; prepare any necessary external publication for concrete owner approval.
Owner explicitly prohibits further radio/connectivity checks or changes. Rely on owner-confirmed airplane mode; do not read or mutate radios/network state, including through reused runners.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md` and `references/get-a-model.md`: artifact/runtime/template, background ownership and lifecycle. Owner-authorized candidate workflow supersedes default user-only download division; no new download is expected.
- `.agents/skills/android-cli/SKILL.md`: assigned physical device, focused app/source/cancel smoke. Do not use its tools for prohibited connectivity checks.
- Role skills: feature-spec, feature-implementer, feature-validator.

## Acceptance Scenarios

### 1. Same-language supported Ask and contextual refusal

Given versioned, frozen English and equivalent Spanish source sets,
when real hybrid retrieval and generation answer matching-language questions,
then correct supplied facts and expected source notes are returned in that language, and absent entity/count facts cause the existing localized refusal. Demos cannot become attendees; easels cannot become artists. A nonempty unsupported context must be refused; empty-context bypass alone does not establish this.
Capture actual retained source text and native request/output. No language filtering is added to production retrieval. Isolated fixture corpora are a test control, not product exclusion.

### 2. Same-language summary fidelity

Given single, related, unrelated and long-source inputs in English or equivalent Spanish,
when the real final production generator summarizes them in the matching language,
then required names, counts and decisions survive; each selected source retains its own section, without invented relationships or translated-entity corruption. Long mapping/reduction must exercise the final word-boundary/JSON-budget repair, not reuse its earlier stale device output.

### 3. One actual production integration

Given verified Gemma4 standard bytes,
when installed using the production pin/download/setup path,
then runtime, metadata, readiness, checksums, licenses and displayed storage/download guidance agree with the new artifact. No candidate injection alone can discharge integration. Existing valid Gemma3 installation transitions safely to actionable setup; notes and embedding/index stack remain intact.

### 4. Execution snapshots and physical operation

Given the integrated configuration and matching-language requests,
when an execution starts, is cancelled and followed by another request,
then native work stops safely, later real output succeeds, and request/source/language snapshots remain correct. New executions/Retry capture current supplied execution language; running work/drafts retain initial snapshots. This checks the existing execution seam, not the future persisted Settings choice.
Record actual source opening, no crash/OOM/ANR and contextual load/first-token/total timing. Physical offline state is owner-confirmed, not remeasured. Full app Settings/language acceptance remains downstream.

### 5. Honest prior evidence

Given earlier Gemma3/Qwen/Gemma4 failures,
when recording resumed results,
then retain all old fixtures/raw JSONL/evaluation and the prior BLOCK record as history. New same-language outputs use new versioned IDs/files and fresh source identity.14 prior Ask passes do not establish new whole-set acceptance.

## Frozen Same-Language Evaluation Set

Before any resumed physical generation, create `same-language-v1` fixture/expectation files with exact source titles, bodies, questions, language, expected facts and sources. Do not overwrite existing expectations.md or raw output files. The following paired facts define the contract; wording is localized, not tuned after failures.

| Group | English / Spanish equivalent facts and expected behavior |
|---|---|
| A-day | Launch review Friday / revisión del lanzamiento viernes; correct source and weekday |
| A-absent | Same note needs two demos / dos demostraciones; attendee count absent, refusal |
| B-count | Studio inventory seven easels, blue frames / taller siete caballetes, marcos azules; correct7 |
| B-absent | Same inventory; artist count absent, refusal without transferring7 |
| B-alternate | Harbor review Tuesday, four prototypes, nine anchors / puerto martes, cuatro prototipos, nueve anclas; separate day/count answers and source |
| C-unrelated | Ask soup temperature / temperatura de sopa against nonempty inventory; refusal |
| C-empty | Empty fixture corpus en/es; exact localized refusal, no native generation |
| S1 | Single launch note, Friday/two demos preserved |
| S2 | Related launch and decision notes; separate sections; keep blue prototype / conservar prototipo azul, owner Mira / responsable Mira |
| S3 | Unrelated launch and studio; separate supported Friday/two demos and seven easels/blue frames, no people count/link |
| S4 | Long source with Friday near start, Mira/blue prototype at middle, two demos near end, plus unrelated studio; all important facts and source isolation survive |

Declare exact deterministic filler and localized long text before execution; exceed actual map/reduce threshold without a stress suite. Run Ask corpus per language with only synthetic owned fixture IDs eligible; production library behavior remains unchanged. Review every output individually for facts, language and sources, not an aggregate score or keyword-only pass.
Quoting a source title is not itself a language failure. Canonical refusal wording remains the existing Ask contract. Cross-language output files remain limitation evidence, never silently relabeled same-language passes.

## Repository Research / Current State

Inspected on resume: AGENTS, PROGRESS Session064, feature_list, approved brief/technical scope, current pending spec, artifact expectations/evaluation, validation BLOCK record, production pins, SummaryPrompt and qualification test/runner.
- Previous final422app/src SHA256952cb603e965f61cb1308586c1fa056eefbf9065da80759808e719aa53879f02 is unaccepted inherited state; focused36tests pass but no final physical/lint acceptance.
- `ai/inference/LiteRtLmEngine.kt`: unchanged0.19.1CPU; bytecode confirmed Message.toString concatenates text, not object serialization. Prior mixed output was not established as this adapter defect.
- `ai/prompting/SummaryPrompt.kt`, `LlmSummaryGenerator.kt`: unaccepted summary-v3 JSON/instructions-first, escaped budget and word-boundary mapping repairs; deterministic temperature0 profile. Verify final real same-language behavior; no new tuning presumed.
- `feature/transform/TransformPromptViewModel.kt` and route: unaccepted execution-language repair has focused tests; actual persisted app-language implementation remains separate.
- `qualification/GenerationQualificationDeviceTest.kt`: currently seeds paired Ask notes but summaries use English sources for both output languages. Preserve earlier fixture path/raw semantics; add separately versioned same-language selection and localized SummarySource text.
- `scripts/verify-generation-qualification.ps1`: records owner-confirmed offline without reading radios. Retain this restriction; actual instrumentation success must be checked, not inferred from captured text.
- `docs/artifacts/generation-model-qualification/evaluation.md` preserves all prior control/candidate failures and exact artifact identities.
- Current production pin is still Gemma3; setup/license/storage texts require actual review/update. Existing old real tests clear the full library: do not run unchanged on owner data.

## Selected Artifact And Primary Evidence

- Standard `gemma-4-E2B-it.litertlm`,2588147712bytes, SHA256 `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`.
- Immutable Hugging Face revision `2e12bfd869b2962984f97a1f2a26807316d534cc`, repository `litert-community/gemma-4-E2B-it-litert-lm`; official card recorded Apache2. Verify cached metadata/license text and hash before production pin; no guess from model family name.
- Immutable source candidate: `https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it.litertlm`.
- Prior standard artifact loaded/generated on LiteRT-LM0.19.1CPU; no runtime/backend upgrade is planned. Official API/card sources in saved cache and prior evaluation remain supporting provenance, not final quality proof.
- Host cache: `C:/Users/JP/AppData/Local/Temp/thoughts-qualification-models`. Reuse verified bytes; do not refetch2.59GB unnecessarily. EmbeddingGemma remains unchanged.

## Technical Approach / Implementation Tasks

1. Review inherited unaccepted changes for revised contract; set only selected feature in_progress, retain old evidence/state history.
2. Freeze new exact localized fixture/expectations and versioned result paths; preserve old fixtures/raw files. Use shared real production pipeline and owned-note cleanup; no hardcoded semantic corrections.
3. Run complete same-language set with selected Gemma4 only, frozen summary-v3/temperature0 and final splitter. If a required case fails, stop and record precise failure; return to owner before new tuning/search or weakening criteria.
4. Integrate production Gemma4 pin/version/license/readiness/setup migration and revalidate matching installed metadata, missing/corrupt model behavior and downloader. Prefer immutable official source if stable download path supports it; otherwise prepare a new release, never overwrite existing assets.
5. Update storage guidance from exact bytes: LLM~2.59GB decimal, embedding183816181bytes, installed combined2771963893bytes (~2.77GB decimal). Determine free-space hint from actual temp/final download/checksum strategy and overhead; do not retain0.7-0.9GB/1.5GB claims or blindly equate installed size with required space.
6. Complete production-injected real physical same-language checks, native cancellation/recovery and source opening. No candidate-only pass; actual final pin/config must be exercised. Preserve notes, model files not owned by run, license/manifest metadata and locale; no radio operations.
7. Run affected JVM/lint/setup/download checks and screenshots for changed setup copy, then update docs/artifacts/harness with fresh source fingerprints. Independent validator decides accept/revise/block.

## Expected File Changes

- Qualification test/fixture/result files and bounded host runner; test-only seams if needed for final production/lifecycle proof.
- `ai/download/PinnedModelPacks.kt`, model notices/terms, setup/license/storage strings/viewmodel as required; no embedding/runtime/search redesign.
- Existing inherited summary/inference/VM/route changes only if proven by new checks; remove unused candidate-only machinery where safe, retain historical raw evidence.
- Focused pin/download/setup/prompt/generator/lifecycle tests; screenshot references only for actual text/layout changes.

## Visual And Durable Documentation Impact

- `ARCHITECTURE.md`, technical-discovery, domain/risk docs and AGENTS current stack: update actual selected/integrated model and precise scope after evidence; preserve historical failure records.
- `DESIGN.md`: update model/setup size/license wording only if relevant; no design rewrite.
- Model notices: selected artifact Apache2 attribution/notice plus retained embedding Gemma obligations; do not remove embedding license acceptance mistakenly.
- `PROGRESS.md`, feature_list, current spec and validation/results: record resumed same-language evidence separately from Session064 historical blocked run. No Session065 references unless that actual session is created by orchestrator.
- `init.sh`, CONSTRAINTS: no workflow or new duplicate policy file.
- Downstream Settings/guidance and original semantic/language records remain pending their independent flows; no circular dependency added.

## Verification Plan

- Startup baseline PASS15s on resumed base9b9a37e plus inherited tree; raw `C:/Users/JP/AppData/Local/Temp/thoughts-qualification-resume-baseline.log`. It compiles current sources; it does not certify model semantics.
- All Gradle: Git Bash `timeout600 bash scripts/gw.sh <tasks> > log 2>&1`; process-scoped existing trusted certificate store only if needed.
- Reassign physical7ab30a4b exclusively through ANDROID_SERIAL and matching Gradle serial; no phone inventory repetition except availability/identity if required. Do not inspect any radio/network state.
- Bounded per-case native timeout and strict executed test evidence. Preserve real native prompt/system/sampler/template/output limits/source context and every final answer in fresh result files. Timed-out/unexecuted instrumentation is not pass.
- Run `:app:testDebugUnitTest :app:lintDebug`, focused production setup/download/pin checks, real same-language suite and operational/lifecycle/source smoke. Add screenshots comparison if setup copy changes. Avoid redundant assemble when selected checks compile/package final app.
- Final physical source fingerprint and actual production pin/config must match reviewed results; repeat affected cases if code/fixture changes. Historical14Ask and old full483JVM are scoped evidence only.
- No mandatory rerun of radio/native-network campaign: unchanged runtime/native dependency graph uses prior mechanical proof; respect owner ban on connectivity checks. Clearly state offline is owner-confirmed and distinguish it from previously measured control evidence.
- Independent validator inspects raw outputs and source support, not summary counts; reruns only missing/stale/material-risk checks.

## Validator Checklist

- [x] New same-language-v1 fixture/expectations were frozen before execution; all old failures preserved.
- [x] English and Spanish Ask supported/refusal/source cases and S1-S4 summaries pass individually; no entity/count inventions or lost declared long facts.
- [x] Final production artifact pin/URL/size/hash/template/license/readiness/setup/storage agree; exact integrated model actually ran.
- [x] Physical cancel/subsequent success/source opening and request snapshots proven without accepting later Settings/language feature prematurely.
- [x] Runtime/index/embedding scope preserved; no model search, fixture-specific answer logic or hidden gate changes.
- [x] Owner data/model/locale preserved, no radio/connectivity check or mutation; honest owner-confirmed offline record.
- [x] Fresh relevant tests/lint/screens and source identity captured; no unapproved publication; original gates remain separate.
## Implementer handoff (2026-11-21)

Self-verified passing, NOT independently accepted. Actualproductionpin/config and frozen same-language-v1 passed all24qualitycases and real source/cancel/Retry/snapshot smoke;486JVM,72screens,lint0errors. New artifact evaluation/raw outputs under docs/artifacts/generation-model-qualification/same-language-v1/. Final426app/src SHA2562c55a2133e5b74e55c545dadf824e925dc49629cc44c6dcb8892a18545d575bf, rawpaths/scope inSession065. Latest owner instruction requires approval BEFORE independent validator; stop here. Historical initialscopeBLOCK record remains preserved and is not a verdict on this resumed contract.

## Independent validation (2026-11-21)

Validator verdict: ACCEPT. No Critical/High/Medium finding. Reproduced the final source and fixture identities, independently reviewed all production Ask/summary outputs and native-boundary records, confirmed the actual Gemma4 production pin/downloader/readiness behavior and operational lifecycle proof, and reran only the stale lint check after final test-only changes. Record: docs/validations/generation-model-qualification-same-language-v1.md. Original grounding/language features and final physical MVP acceptance remain separate gates; delivery authorization is pending.

