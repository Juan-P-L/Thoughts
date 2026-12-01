# Feature Implementation Spec: Grounded Ask answer revalidation

## Source Feature

- id: `ask-ai-grounded-answer`; area: ask-ai; resume status: blocked, not accepted.
- Base: `ad33d397ec0d37dffa486811abb3db3eb4ee212d`; issue39; branch feature/ask-ai-grounded-answer.
- Dependencies: accepted hybrid-ranking, ask-ai-chat-ui, ask-ai-answer-pipeline, generation-model-qualification and app-language-and-ai-guidance.
- Original issue39 semantic contract is resumed; merged PR41 accepted engineering only. Preserve its history and all original blocked output/validation evidence; a new semantic completion PR is needed after acceptance.

## Goal

Independently close the original semantic Ask feature under the approved same-language EN/ES contract using current Gemma4 E2B, persisted app language, real grounded output and trustworthy app-owned sources. Production already appears implemented; prefer scoped revalidation and meaningful missing tests over rewriting accepted code.

## Non-Goals

- Model/prompt/retrieval tuning, new models, exhaustive evaluation or stronger multilingual guarantees.
- Translation/cross-language/mixed-note quality is best effort, with existing visible guidance; every note stays eligible.
- Saving Ask answers, persisted conversations, follow-ups, cloud inference, accounts or new schema/dependencies.
- Reopening accepted qualification/language features or accepting final physical MVP automatically.
- No radio/connectivity checks or changes; owner-confirmed offline state is distinct from measured proof.

## Job Story / Users And Permissions

When I ask a question in the selected language about same-language notes, I want supported facts or an honest refusal plus inspectable source notes, without changing my notes or leaking them off device. The sole local user has existing readiness gates; no new permissions.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md`: current runtime ownership, per-request conversations, cancellation; no new API/model work.
- `.agents/skills/navigation-3/SKILL.md`: existing source navigation and retained session lifecycle; no migration.
- `.agents/skills/android-cli/SKILL.md`: only when focused device checks are necessary, exclusive serial and safe fixtures.
- Role skills: feature-spec, feature-implementer, feature-validator.

## Acceptance Scenarios

### 1. Supported facts and app-owned sources

Given same-language notes/questions/output in EN or ES and ready Ask,
when current production hybrid retrieval/generation answers,
then supported day/count facts are correct, the answer uses only supplied context, and source identities match retained context. Sources start collapsed and expand to snapshots; a source opens the current real note, never a new blank note. Returning clears the Ask exchange according to existing navigation policy.

### 2. Contextual and empty refusal

Given a note with two demos but no attendee count, or seven easels but no artist count,
when asked for the absent people count,
then real generation refuses rather than transferring object numbers. Given unrelated nonempty context, it refuses the unsupported fact too. These are native nonempty-context cases, not empty-retrieval shortcuts.
Given empty/invalid/stale/deleted/non-fitting context,
when Ask executes,
then the exact localized refusal completes with zero native generation and no sources:
`The notes do not contain enough information to answer this question.` / `Las notas no contienen información suficiente para responder a esta pregunta.`

### 3. Fresh language and immutable snapshots

Given a running or completed Ask exchange,
when Settings language changes and the shell recomposes/recreates,
then the current question/answer/request/source snapshots retain their execution state. A later question captures the newly selected app language, never device locale or previous turns. Fresh source edits appear only in subsequent request snapshots.

### 4. Failure, cancellation and competing navigation

Given streaming, a failed stream, unavailable model or pending source lookup,
when Stop/clear/replacement/tab/setup exit or an error occurs,
then partial answer/source metadata cannot reappear through late emissions; typed feedback and a new request remain usable. A deleted source shows unavailable feedback without navigation or writes. A newer source click or cleared session invalidates older noncooperative lookups. Configuration recreation retains the current exchange, not a second invocation.

### 5. Bounded and untrusted input

Given long question/title/chunks or note instructions to ignore the task,
when assembling context,
then rendered request budgets, source caps, valid chunk hashes/offsets/version/revisions and current titles are enforced. Untrusted note text stays in quoted data; no claim that prompting alone guarantees immunity to arbitrary attacks. Questions, answers and source mappings remain ephemeral and note content/timestamps/tags/provenance are not mutated by answering.

## Repository Research

### Files Inspected

- AGENTS/PROGRESS/feature_list, CONTEXT, build-brief, domain-model, technical-discovery, risks and DESIGN.
- `ai/answering/LlmAskAnswerGenerator.kt`: validates current note/chunk identities, score/offset/hash/version, caps context, deterministic empty refusal, typed errors, cancellation.
- `feature/askai/AskAiViewModel.kt`: immutable request language, memory-only exchange, generation/source lookup tokens and source existence checks.
- `ui/askai/AskAiRoute.kt`: passes explicit AppLanguage; `Navigation.kt` and existing source editor route.
- `AskAnswerPersistenceTest`, `AskPromptTest`, `AskAiViewModelTest`: current source/no-write/budget/refusal/error/language/race coverage.
- `androidTest/.../askai/AskAiTest.kt`: stream/Stop/clear/replacement/navigation/recreation/source-open/deleted source cases.
- `androidTest/.../settings/AppLanguageSettingsTest.kt`: actual persisted preference routes to Ask and Summary; destructive library/setup fixtures.
- `docs/artifacts/generation-model-qualification/same-language-v1/evaluation.md`: actual production Gemma4 physical outputs and operational source-open/cancel/request boundaries.
- `docs/artifacts/summary-language-per-execution/revalidation-evidence.md`: model for precise relevant-source/artifact identity reuse, not a whole-tree assertion.

### Existing Coverage / Gaps To Establish

Current code already implements the target behavior; old Gemma3 blocked outputs do not describe the current model contract. Accepted Gemma4 cases cover day/object-count/absent entity/unrelated/empty cases in both languages and actual source opening. The remaining work is establishing exact relevant-file freshness and current route/lifecycle/no-write coverage. Inspect individual assertions before adding tests; do not mirror already-covered implementation mechanically.

## Technical Approach

1. Map each scenario to concrete current tests and accepted physical output records. Check actual native supplied context, requested language, sampler, source identities and exact refusals; review all14nonemptyAsk+2empty individually, not only pass counts.
2. Compare relevant accepted473dba7 Git blobs and current raw-file manifests: Ask generator/prompt/request/engine/pin/AI wiring, retrieval/embedding code/dependencies, qualification fixtures/code and preserved native/output artifacts. Include production UI source-opening proof separately from newer app-language shell proof. Record every mismatch and scope its effect.
3. Reuse unchanged physical inference only if its tested implementation/runtime/fixture/contract is identical. If a changed relevant path affects semantics, rerun only those real synthetic cases with safe owned fixtures. Do not silently use model-fake outputs as semantic proof.
4. Add only meaningful missing regression(s), preferably combined state/source/no-write/language boundary cases; production changes only for reproduced narrow defects. No prompt tuning without returning a concrete planning blocker.
5. Run focused generator/persistence/prompt/VM suites and current Ask UI plus app-language Ask route checks on one disposable emulator. Preserve typed source race checks and explicit-source navigation assertions.

## Expected File Changes

- This spec, selected feature_list evidence/status, PROGRESS session, new artifact manifests/evidence and independent validation record.
- Focused existing JVM `ai/answering`, `ai/prompting`, `feature/askai` tests, or one instrumented Ask lifecycle test only where an actual gap exists.
- Production code is not expected to change; any fix must be justified and reverified.

## Visual Design Impact

No planned visual changes. Keep current Material3 Ask/source/guidance/accessibility. Existing screenshot comparison may be reused if rendered production/test-preview code is unchanged; rerun/update only for intentional visual changes.

## Durable Documentation Impact

- PROGRESS and feature_list: required verified state/evidence; preserve all accepted feature objects and historical blocked evidence.
- Original `docs/validations/ask-ai-grounded-answer.md` remains historical; create a separately named current same-language validation record rather than replacing failed history.
- ARCHITECTURE, AGENTS, DESIGN, domain/technical/risk docs: no routine rewrite; update only a current blocker/status claim materially contradicted by final acceptance, keep historical sections historical.
- init.sh unchanged non-blocking startup gate; no new CONSTRAINTS or other harness documents.

## Implementation Plan / Tasks

- [x] Establish scenario-to-test/physical-output matrix and precise source/artifact identity.
- [x] Fill demonstrated lifecycle/source/no-write verification gaps without feature expansion.
- [x] Run focused checks, inspect raw evidence, capture final raw-byte source manifest and cleanup fixtures.
- [x] Mark passing only after required checks; independent validator must accept before parent persists accepted/commits/publishes.

## Verification Plan

- Startup baseline PASS19s on current base: `timeout600 bash ./init.sh`, raw `C:/Users/JP/AppData/Local/Temp/thoughts-grounded-resume-baseline.log`. Do not repeat post-change assemble if focused tasks compile affected variant.
- All Gradle through Git Bash `timeout 600 bash scripts/gw.sh ... > log 2>&1`; documented `--offline` is acceptable only for existing cached unchanged dependencies if host TLS requires it.
- Focused JVM: `:app:testDebugUnitTest --tests '*AskAnswerPersistenceTest' --tests '*AskPromptTest' --tests '*AskAiViewModelTest' :app:lintDebug` plus new named suite if justified.
- Focused device: `:app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.askai.AskAiTest,com.thoughts.app.settings.AppLanguageAskExecutionTest` plus only new necessary case. Confirm the exact class name from source before running. Set exclusive inventoried ANDROID_SERIAL and matching injected serial.
- Existing device fixtures clear library/setup: run only on a disposable emulator, NEVER the personal phone. Inventory availability only; do not inspect/mutate radios or system locale. No manual adb tap/dump loops.
- Safe model reuse avoids a new download/phone experiment unless current semantic identity cannot be established. If unavoidable, use existing owned-note filtered qualification seam, preserve personal data/model/setup and record the precise missing evidence before execution.
- No broad JVM/screens/native-network/model campaign by default. Validators inspect raw XML/logs/JSONL/manifests and rerun only focused missing/stale/contradictory checks.

## Evidence To Capture

Base/current revision; exact commands/log/XML counts; final ordinal slash-path/TAB/lowercase raw-file SHA256/LF UTF8noBOM manifest; per-scenario assertions; accepted-v-current relevant blob IDs and artifact hashes; every reviewed Ask output's expected facts/source/refusal/language. Record fake UI scope versus real native semantic scope distinctly, original historical failures and final gate still pending.

## Validator Checklist

- [ ] All five scenarios covered by fresh checks or exact justified unchanged evidence.
- [ ] Supported facts and contextual nonanswer refusals hold individually in EN/ES; empty bypass separate.
- [ ] Current Settings language and source navigation/races/no-write/snapshot lifecycle verified.
- [ ] No inference of arbitrary grounding guarantees, translation support or final MVP acceptance.
- [ ] Manifests/reuse match exact relevant current code and artifact identities; no unsupported whole-tree claim.
- [ ] No obsolete prompts/models, personal-data clearing, radio operations or unrelated scope changes.
- [ ] Raw evidence and passing state ready for independent acceptance; no publication by implementer.