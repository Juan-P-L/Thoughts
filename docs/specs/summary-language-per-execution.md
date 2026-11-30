# Feature Implementation Spec: Summary language per execution

## Source Feature

- id: `summary-language-per-execution`; area: ai-actions; status at resume: blocked.
- Accepted dependencies: `summarize-selection`, `generation-model-qualification`, `app-language-and-ai-guidance`.
- Source: feature_list.json; current main base `db7794074ad3aedccb76e00b0367718914124cb8`.
- Reused branch/worktree: feature/summary-language-per-execution; issue27, draft PR28.
- Parent merge84d46ee refreshes the branch to the exact current main tree. Historical80c5bf6 and the named stash preserve prior work; do not reapply obsolete prompt experiments.

## Goal

Independently close the original language feature under the approved same-language English/Spanish contract. Each new summary and Retry uses the persisted app-language choice. Running work and completed/edited drafts retain their execution snapshots. Existing merged implementation is the starting point; add only missing focused coverage or a narrow demonstrated fix.

## Non-Goals

- No model search, model/sampler/template change, context expansion, cache reset or forced output variation.
- No new Settings/provider implementation, device-language following or automatic language detection/filtering.
- No translation guarantee for mixed/cross-language sources, no auto-rerun on language change and no changes to Ask scope.
- No automatic acceptance of ask-ai-grounded-answer or final physical MVP acceptance.
- Do not overwrite historical failed outputs, rejected prompts or accepted feature evidence.

## Job Story / Users And Permissions

When I change English/Español in Settings, I want my next summary or Retry to use that choice, while my running request and existing draft remain unchanged. The sole local owner retains existing notes/models and draft-until-save behavior. User authorizes completing and publishing the reused PR; merge remains owner-only.

## Relevant Skills

- `.agents/skills/android-cli/SKILL.md`: select an exclusive device only if focused device coverage is required; preserve owner data.
- `.agents/skills/litert-lm/SKILL.md`: verify native request/lifecycle evidence; preserve existing single-owner CPU runtime and conversation boundaries.
- Role skills: feature-spec, feature-implementer, feature-validator.
- No testing infrastructure skill is needed: existing JUnit/coroutine/Compose harness is already sufficient.

## Acceptance Scenarios

### 1. New sessions use the selected setting

Given Settings is English or Español, independently of Android locale,
when a new Transform prompt session is opened,
then its first SummaryRequest captures en or es respectively. Leaving a completed session, changing the setting and opening a new session uses the new value. The source notes are not translated or edited by this setting.

### 2. Retry after Stop and failure captures the current choice

Given a retained prompt which started in en or es and is stopped or failed,
when the app-language setting changes and Retry is activated,
then a fresh job/request reloads current source notes and captures the new choice. Cover en→es and es→en for both stopped and failed states. Changing the setting alone starts no request. No test requires a different output string for identical valid input.

### 3. In-flight and loading snapshots remain fixed

Given a request has been admitted in one language,
when the setting changes while source loading or streaming/multi-stage generation is in progress,
then that entire execution retains its captured language and source snapshot. Later map/reduce/section calls cannot pick up the new language. Recomposition/recreation cannot clear text, translate it or start another job.

### 4. Drafts and save remain fixed

Given completed or owner-edited draft text,
when the setting changes and the existing prompt recomposes/recreates,
then its text, request/job count and execution-associated generated title remain unchanged; saving still uses that draft and its captured sources. A new session may use the new language. Do not infer this property from a newly created ViewModel.

### 5. Real same-language output

Given localized English and Spanish source fixtures with equivalent declared facts,
when the production Gemma4 E2B configuration summarizes them,
then output is in the requested language and preserves required facts and per-source sections. Historical cross-language failures remain documented limitations. Mechanical request tests do not alone establish output language.

## Repository Research

### Files Inspected

- AGENTS, PROGRESS, feature_list; CONTEXT, build-brief, domain-model, risk/technical discovery and DESIGN; approved same-language clarification.
- `Navigation.kt`: waits for AppLanguageStore and passes AppLanguage.code to new prompt factory; retained viewModel ownership is separate from factory recreation.
- `ui/TransformPromptRoute.kt`: Retry explicitly calls viewModel.retry(language.code).
- `feature/transform/TransformPromptViewModel.kt`: initial constructor language, retry argument, executionLanguage captured before source-loading coroutine, immutable SummaryRequest, current source reload, completed-state Retry refusal.
- `domain/ai/SelectionSummary.kt`, `ai/prompting/SummaryPrompt.kt`, `ai/summarization/LlmSummaryGenerator.kt`: immutable request snapshot, summary-v3 and per-source/long-input language propagation.
- `TransformPromptViewModelTest.kt`: existing en→es→en stopped Retry/in-flight request coverage; failure and completed/edit/source-load transitions need explicit coverage audit.
- `settings/AppLanguageSettingsTest.kt`: persisted setting → UI summary es → stopped Retry en, plus earlier-request es retained; no physical model output claim.
- `qualification/ProductionQualificationOperationalTest.kt`: accepted real native cancellation/Retry both ways, source snapshots and completed-draft retention.
- `qualification/SameLanguageQualificationDeviceTest.kt`: real same-language summary set; accepted production fixture/output/boundary artifacts.
- `docs/validations/generation-model-qualification-same-language-v1.md`, `docs/validations/app-language-and-ai-guidance.md` and prior80c5bf6 spec: acceptance scope and historical distinction.

### Existing State / Gaps

Production behavior appears already implemented by the two accepted predecessors. This feature remains blocked because their acceptance deliberately did not accept the original record. The work is a focused lifecycle/semantic evidence closure, not a reason to duplicate the implementation. Determine exact coverage gaps before adding tests.

## Technical Approach

1. Trace setting → factory/retained entry → request snapshot → prompt/native call; document the current flow and remove stale claims that main still lacks the execution fix from this pending feature's handoff only.
2. Add deterministic regressions only for missing scenario transitions, especially failed Retry, loading-time capture, completed/edited retained draft and job/source reload counts. Use existing repository/generator fakes and TestCoroutineScheduler.
3. Add/extend a focused Compose test using the real persisted AppLanguageStore/shell where existing coverage does not demonstrate a required Settings/new-session/retained-draft transition. No device locale/radio mutation.
4. Reuse accepted real same-language Gemma4 outputs/native lifecycle only after comparing relevant runtime/generator/prompt/request/test source identities against the tested revision. Record exactly what is unchanged and what new route coverage supplies.
5. If evidence is stale or a production fix changes generation/lifecycle, run only the affected actual same-language/native case on an available compatible physical phone, not the entire model-comparison campaign.

## Expected File Changes

- `app/src/test/.../TransformPromptViewModelTest.kt`: only missing lifecycle regressions.
- `app/src/androidTest/.../settings/AppLanguageSettingsTest.kt` or dedicated transform test: missing persisted-setting route transitions; reuse existing fixture conventions.
- Production route/ViewModel only if a new test reveals a concrete contract violation; no speculative refactor.
- This spec, selected feature_list record, PROGRESS and focused validation/evidence under docs/artifacts or docs/validations.
- No schema, model pin, dependencies, manifest, screenshot references or initialization-script changes expected.

## Visual Design Impact

No new user-visible component or visual layout is planned. Preserve DESIGN and the accepted language selector/guidance. Screenshot rerun/reference changes are unnecessary unless a demonstrated repair changes rendered output.

## Durable Documentation Impact

- PROGRESS/feature_list: record resume, actual test/evidence freshness and eventual independent acceptance; preserve old blocked evidence.
- ARCHITECTURE and docs/technical-discovery/domain-model: update only stale descriptions directly concerning this feature if necessary; keep historical sections labeled as historical.
- AGENTS, DESIGN, init.sh: no workflow/design change required.
- CONSTRAINTS: no new file/rule; existing snapshot/offline boundaries suffice.
- Original model-quality and final acceptance records remain separate.

## Implementation Plan / Tasks

- [x] Audit existing coverage and relevant-file evidence freshness; name each acceptance scenario's proof.
- [x] Add only missing deterministic and persisted-setting route coverage; fix demonstrated behavior if necessary.
- [x] Run focused verification, preserving raw evidence and source manifest.
- [x] Update selected pending docs/state and hand off to independent validator.

## Verification Plan

- Startup baseline PASSED19s: Git Bash `timeout600 ./init.sh`; log `C:/Users/JP/AppData/Local/Temp/thoughts-summary-language-resume-baseline.log`, current main tree before spec changes. No phone/radio operations.
- All agent Gradle calls: Git Bash `timeout 600 bash scripts/gw.sh <tasks> > <log> 2>&1`. Do not repeat init after focused compiling tasks.
- Focused JVM: `:app:testDebugUnitTest --tests '*TransformPromptViewModelTest'`; add prompt/generator suites only when that code or relevant evidence needs checking.
- Focused device: `:app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=<selected language/transform class> -Pandroid.injected.device.serial=<exclusive serial>`, with ANDROID_SERIAL assigned. Enumerate availability first; do not assume emulator/phone identity.
- Existing AppLanguageSettingsTest teardown clears the library/setup: run it only on an explicitly assigned disposable emulator. Do not run that destructive fixture unchanged on the personal phone. New phone fixtures must use owned IDs and restore preferences/manifests.
- Reuse accepted same-language-v1 output files and operational boundary only with relevant-file freshness proof. If unavailable/stale, execute a small real summary/lifecycle case with exact production pin; strict executed assertions, not adb exit status alone.
- Run focused lint only if code/tests change; no broad JVM/device/screenshot/no-network/model rerun without new failure or material evidence gap.
- Owner explicitly prohibits further radio/connectivity checks or changes. Trust owner-confirmed airplane mode; do not read/mutate radios or network state through reused runners.

## Evidence To Capture

Source base plus final per-file/canonical manifest; exact command/log/XML counts; acceptance-scenario matrix; setting values, actual request/source/job counts and draft retention; real output/boundary paths and relevant-file identity comparison explaining reuse. Record device/Android only for actual new device runs, owned fixture cleanup and preservation. No personal note text in logs; synthetic fixture capture only.

## Validator Checklist

- [ ] Current persisted-language flow, stopped/failed Retry both ways, loading/in-flight and completed/edited draft cases have focused evidence.
- [ ] New session uses the current choice; a retained draft/request is not silently replaced or auto-rerun.
- [ ] Real same-language EN/ES output evidence is fresh for relevant code or affected cases were rerun.
- [ ] All historical experiments/outputs remain preserved; no cross-language requirement silently reintroduced or fact requirement relaxed.
- [ ] No destructive device fixture on owner data and no radio/connectivity inspection or mutation.
- [ ] Feature state/evidence match actual checks; passing is not accepted. No unrelated original gate inferred accepted.
- [ ] Reused PR28/issue27 are updated only after independent acceptance; no merge/force push/history rewrite.
## Implementer handoff (2026-11-30)

Self-verified passing. No production changes were needed;3focusedVM regressions and1new retained-shell lifecycle case close missing transitions. Fresh18JVM/2device0fail and lint0errors6warnings. Evidence and452-file manifest: docs/artifacts/summary-language-per-execution/. Exact23relevant accepted source/dependency blobs and5physical artifact blobs match473dba7; physical quality/native lifecycle reused with explicit scope. Independent acceptance remains pending; original grounding/final gates unchanged.
