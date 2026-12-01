# Feature Implementation Spec: Final physical offline MVP acceptance

## Source Feature

- id: `mvp-offline-acceptance`; area: quality; planning status: `not_started`.
- Base: `21bc2226604a2214458f4b48d08fb006e1e923cb`; issue #55; branch `feature/mvp-offline-acceptance`.
- All nine declared prerequisites in feature_list.json are accepted. This task validates their integrated loop, not a new product epic.

## Goal

Demonstrate the retained MVP on the connected compatible physical phone, using the current production Gemma4/EmbeddingGemma configuration and same-language EN/ES facts. Record a fresh functional run and genuine owner manual acceptance, preserving personal data and distinguishing prior evidence from this final run.

## Non-Goals

- No new feature, model search, tuning campaign, cloud fallback, model picker, translation guarantee or exhaustive benchmark.
- No deferred Ask save-as-note, generated-note provenance UI, Transform presets or dedicated Generate note action.
- No personal-library wipe, uninstall/pm-clear, system language/security changes, automatic download, or reading/changing radios/network state.
- No claim that automation or a UI dump substitutes for actual human screen-reader listening/manual acceptance.

## Job Story / Users And Permissions

When I use my notes without connectivity, I want capture, index, summaries, grounded questions and backup to work together reliably. The sole owner has connected the phone and authorized acceptance execution; no new publication permission is assumed. The parent owns any final commit/publication decision.

## Relevant Skills

- `.agents/skills/android-cli/SKILL.md`: selected physical-device UI/layout inspection and evidence.
- `.agents/skills/litert-lm/SKILL.md`: real native model ownership/cancellation/lifetime evidence; no API/runtime change planned.
- Role skills: `feature-spec`, `feature-implementer`, `feature-validator`.

## Acceptance Scenarios

### 1. Identity, preservation and offline condition

Given the connected physical phone with existing app/models/personal notes,
when the final current debug build is installed with replacement only and acceptance begins,
then record physical model/Android/API, APK/revision/source identity, runtime/pin/size/hash, and original data/setup/language identities without exposing personal text in committed evidence.
Owner confirms airplane mode for this run. Do not query or mutate airplane/Wi-Fi/data/default-network state, including reused runners. If current owner confirmation is missing, request it as a manual attestation, not a device probe.

### 2. Capture, organize, search and automatic indexing

Given uniquely identified owned EN/ES fixture notes with frozen expected facts,
when notes are created/edited and tagged through production flows,
then contents/timestamps/tags persist, search finds the note, background chunk/embed reaches usable index state, and Notes stays usable.
At least one real MainActivity editor/save/search interaction is demonstrated; repository assertions supplement rather than replace all UI proof. Never use clearLibrary/clearAiSetup helpers on this phone.

### 3. Summaries and reviewed saving

Given same-language notes and selected app language,
when production summaries cover S1 single, S2 related, S3 unrelated and S4 long input in EN and ES,
then individually review required facts, names/counts/decisions and one section per source, with no invented relationship or instruction echo.
When a reviewed completed summary is saved through the normal generated-note path,
then exactly one Generated Note stores the edited result and existing origin/result/source metadata; it appears/readable in Notes. Ask answer saving and provenance UI are not required.

### 4. Grounded Ask and sources

Given current production hybrid retrieval over fixture notes,
when supported and absent-entity/count questions run in EN and ES,
then correct facts/source snapshots or honest localized refusal are shown. Include nonempty irrelevant context and empty-context bypass; do not certify contextual refusal from the empty case alone.
Exercise actual MainActivity answer -> Sources -> correct editor body. Do not log personal retrieved contents. A fixture-only result filter, if required for data privacy, must be documented as an automation seam; manual whole-library UI evidence remains separate.

### 5. Language, lifecycle and usability

Given English initial default and persisted English/Español Settings,
when the owner switches language, starts/retries work, stops generation and navigates/recreates,
then UI/guidance and new requests follow the explicit setting, while running/draft snapshots retain their original language/sources. Device locale is unchanged.
Cancel real native generation and complete a subsequent request; Notes/navigation remain usable. Record contextual timings and observed memory only, no numeric acceptance threshold. No crash/OOM/ANR occurs in the bounded observed run.

### 6. Backup and recovery

Given owned source notes/tags plus a saved summary,
when export/import use the production backup path,
then notes, tags, timestamps, AI-result/provenance links round-trip; imported disposable index is rebuilt and notes remain readable/editable.
For automated phone import, create an owned-only archive through the existing backup format/repository, excluding unrelated owner rows; compare normalized owned primary/relationship state, not regenerated index IDs. Never restore an arbitrary full personal archive into the live library to test this.
Exercise one bounded real restart/reindex recovery of an owned persisted interrupted note, plus manual Settings progress/cancel/retry visibility. Prior ENOSPC/corrupt-pack fault tests may be reused by exact relevant identity: do not corrupt the owner's model files or fill storage.

### 7. Genuine manual final review

Given a final installed current build, meaningful owned fixtures and successful agent-executable checks,
when the owner walks Notes/editor, Transform/summary/save, Ask/sources, Settings language/index/backup and observes responsiveness/accessibility,
then record the owner's actual findings and acceptance, exact revision/device and performed scope. Confirm airplane attestation and same-language output fidelity.
If the agent cannot hear TalkBack or operate a protected document picker, leave those exact observations pending for the owner; do not invent a pass. Existing accepted accessibility evidence can support unchanged semantics, but cannot itself be called this fresh final physical manual review.

## Repository Research

### Files Inspected

- AGENTS, PROGRESS, feature_list; CONTEXT, build-brief, domain/risk/technical docs and DESIGN.
- `qualification/SameLanguageQualificationDeviceTest.kt`: opt-in real engine/Hilt, owned fixture cleanup, frozen asset, raw native boundary; filters retrieved result hits to owned IDs.
- `qualification/ProductionQualificationOperationalTest.kt`: actual MainActivity sources/editor plus real native Stop/close/Retry snapshots; owned fixtures and manifest restoration.
- `transform/RealSummaryDeviceTest.kt`, `navigation/AppNavigationTest.kt`: older generic helpers clear library/setup and must NOT run unchanged on the personal phone.
- `recovery/RecoveryRestartTest.kt`: two independent processes and owned INDEXING note; no model required, cleanup in verify.
- `ui/settings/BackupSettingsRoute.kt`: SAF CreateDocument/OpenDocument, localized progress/errors and backup/reindex exclusion.
- `data/backup/ObjectBoxBackupRepository.kt`: export snapshot of all primary rows; import upserts archived IDs, replaces links/index for those notes, clears global manifest and requests recovery.
- `domain/index/LibraryReindexer.kt`: process-owned start/cancel/progress state.
- `scripts/verify-generation-qualification.ps1`: strict executed-test detection and owner-confirmed offline marker, no radio reads.
- Existing frozen `androidTest/assets/qualification/same-language-v1.json` and accepted production/operational artifacts.

### Available Identity / Gaps

Read-only inventory: physical `7ab30a4b`, `24129PN74G`/`dada`, Android16/API36; emulator5554/5556 also exist, so explicitly assign the phone. Planning changed no phone state. Current physical model installation, foreground/unlock, selected app language and owner manual availability remain execution checks/attestations; do not assume past phone state.

## Technical Approach

1. Reuse fixed same-language-v1 notes/facts/expected sources; preserve earlier outputs. Declare a small final acceptance matrix before observing new output; do not weaken difficult cases or add candidates.
2. Add only a small opt-in final acceptance test/driver where needed to join existing production ports and actual UI. Use production Hilt generators/retrieval/indexing/save/backup; deterministic fakes cannot certify final real generation.
3. Before mutations, snapshot original primary IDs/content hashes/times/links, setup/license/model metadata, index manifest and app-language preference. Capture personal data privately only when required to restore; never commit personal archives or raw personal context. Restore original preference/manifest where safe and purge only recorded owned IDs/relations/jobs/results/files. Preserve newly legitimate owner data; stop if concurrent edits make restoration ambiguous.
4. Install APKs with compatible replacement signing only, never uninstall or clear app data. Tests that clear library/setup run only on a disposable emulator if separately necessary, not as the physical acceptance.
5. Keep owned-only backup roundtrip test separate from manual SAF picker interaction. For actual export, keep archive app-private/owner-selected and don't pull/commit a full personal backup. Document which repository/UI layers each proof covers.
6. Scope any supporting fix to an actual reproducible acceptance blocker, rerun affected checks and record revision freshness. If a substantial new feature is needed, stop with an explicit repair brief instead of silently expanding this acceptance task.
7. Complete agent checks first, then prepare a short owner manual checklist and leave the phone with useful fixtures/current app visible. Wait for actual owner results before self-marking passing.

## Expected File Changes

- New opt-in `androidTest/.../acceptance/*` and minimal debug entry point only if current production ports cannot be reached safely; no release feature planned.
- Optional `scripts/verify-mvp-acceptance.ps1`: strict bounded host orchestration, selected serial, no connectivity commands, raw result capture and owned cleanup.
- `docs/artifacts/mvp-offline-acceptance/*`: matrix, synthetic output review, identities, source manifests, manual result and scoped reused-evidence identities.
- Spec, validation record, PROGRESS and selected feature evidence/status. Update current docs only where final accepted status/actual limitation needs it.

## Visual Design / Durable Documentation Impact

- No UI/design change planned; preserve existing Material3/accessibility and guidance. Screenshot comparison only if supporting UI code changes.
- ARCHITECTURE/CONSTRAINTS/AGENTS/init: no new architecture/rules/startup mode needed; init stays non-blocking version/build baseline.
- Build-brief/domain/technical/risk docs: concise current final status/known limitations if acceptance resolves their pending claims; preserve historical failures and same-language boundary.
- PROGRESS/feature_list: accurately distinguish executed automated physical proof, reused prerequisite evidence, genuine owner manual result and unresolved items. No passing without required manual result.

## Implementation Tasks

- [ ] Freeze final matrix and preservation/cleanup plan; verify installed revision/artifact identity safely.
- [ ] Run fresh physical production same-language outputs and owned integrated loop with real save/backup/recovery and actual UI proof.
- [ ] Inspect raw outputs, note data preservation, native cancellation/closure and observed responsiveness/errors.
- [ ] Prepare final installed app/fixtures and obtain owner manual review/offline attestation.
- [ ] Clean owned data/settings/files, write exact evidence/fingerprint and hand off to independent validator.

## Verification Plan

- Startup baseline PASSED20s: `timeout600 ./init.sh`; log `C:/Users/JP/AppData/Local/Temp/thoughts-mvp-acceptance-baseline.log`, base above. Ignored local.properties copied; no dependency/source/global changes.
- All Gradle via Git Bash `timeout600 bash scripts/gw.sh <tasks> > log 2>&1`; post-change focused JVM/device compilation as appropriate. Do not repeat init/assemble if required test tasks package the final variant, except installing the actual phone APK requires packaging.
- Physical runner uses exclusive `ANDROID_SERIAL=7ab30a4b` and matching injected serial if Gradle device task is used. Prefer explicit opt-in class invocation; never default connected suite on the personal phone. Device inventory names are evidence, not hardcoded product rules.
- Strict instrumentation `OK(n tests)` and assertions must actually execute; inspect stdout/stderr/results. Capture fresh synthetic production outputs (EN/ES S1-S4, supported/contextual-refusal/empty Ask), source navigation, reviewed saved summary, persisted preference and native cancel/recovery.
- Owned backup roundtrip compares primary notes/tags/timestamps/origin/AI links and reindexed usability. Two-process recovery requires different recorded PIDs and actual post-startup assertions; no killed/unexecuted test counted.
- Crash/ANR/OOM observations must be associated with the bounded app run/revision; do not export unrelated personal/system logs wholesale. Zero HTTP attempts can be measured by existing app-owned hook without consulting phone connectivity. Reuse native no-network guard evidence only after relevant runtime/dependency identity check, and state its original ABI scope.
- Reuse accepted first-launch English-on-Spanish-base/accessibility/fault injection proof where exact relevant files match; don't clear preferences or corrupt personal files to repeat these cases. Record source/artifact identities and remaining manual physical observations.
- No exhaustive/full repeated host campaign required for unchanged release code. Run focused tests for added harness/supporting changes and lint; screenshots only if UI differs. No numerical timing gates.

## Evidence / Validator Checklist

- [ ] Fresh physical build/device/runtime/model identities, final source manifest and frozen expectations match actual outputs.
- [ ] Complete retained loop and all same-language quality categories have raw proof plus genuine owner manual findings.
- [ ] Save/backup/index/recovery use real production paths; UI vs repository seams are explicit.
- [ ] No destructive generic test, personal note/context leak, unowned cleanup, radio query/change or unsupported offline-measurement claim.
- [ ] Notes/setup/models/preferences restored or explicitly handed back to owner; no pending owned fixture/process/checkpoint.
- [ ] No crash/OOM/ANR observed in bounded run; usable Stop/recovery and accessibility honestly reviewed.
- [ ] Independent acceptance follows actual evidence; all required pending manual checks remain non-passing until answered.

## Implementer handoff (2026-12-01)

Fresh physical automated phases and owner manual result are documented in docs/artifacts/mvp-offline-acceptance/. Owner confirmed Todo revisado OK y modo avión activo; latest testAPK cleanup strictOK1test and original language restored. Auxiliary manualseed has no strictpass and is not counted. Source455files SHA25645d95bbce222a48255255766202c2f66db9a96528db19f19fc52dd8a46768054 unchanged; no release changes, radio checks or model tuning. Self-verified passing, independent validator next; no commit/push/accepted by implementer.
