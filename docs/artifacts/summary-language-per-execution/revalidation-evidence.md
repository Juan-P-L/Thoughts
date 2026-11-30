# Summary language per execution: focused revalidation (2026-11-30)

## Target and result

- Feature summary-language-per-execution; issue27, reused draftPR28. Main base db7794074ad3aedccb76e00b0367718914124cb8; parent merge84d46ee restores exact main implementation while preserving historical80c5bf6 and named stash. No obsolete prompt experiment was applied.
- Implementer self-verification: passing, not independent acceptance. No production source changed: only3new JVM regressions and1new instrumented lifecycle case. Existing Settings language provider, Gemma4 pin, summary-v3, sampler, runtime, schemas, dependencies and UI remain unchanged.
- Final452app/src files canonical SHA256 f2f0e03dea835b5afabb106b6abeaa32db2adb5bc7b4d116b32aed886063ef60. source-manifest.tsv is ordinal-sorted repository-relative slash path+TAB+lowercase SHA256(raw file bytes)+LF; outer hash uses UTF8 without BOM. No source changes after verification.

## Acceptance coverage

| Scenario | Evidence |
|---|---|
| New session reads current selected language | New SummaryLanguageLifecycleTest runs an initial EN entry, retains/edits/saves it after switching preference to ES and recreating, then opens a new entry and captures ES; same original note selected. |
| Retry after Stop in both directions | Existing VM retrySnapshotsCurrentLanguageAndDoesNotRewriteExistingDraftOrRunningRequest exercises EN→ES→EN; fresh AppLanguageSummaryExecutionTest exercises persisted preference ES→EN through actual shell/route. Physical native Stop/close/Retry both ways is reused below. |
| Retry after failure, both directions, fresh sources | New failedRetryReloadsSourcesAndCapturesBothLanguageDirections transitions GENERATION_FAILED→ES and MODEL_UNAVAILABLE→EN, checks new job IDs, original requests remain unchanged and fresh source revisions appear in each new request. |
| Capture before suspended source read | New loadingAdmissionCapturesLanguageBeforeSuspendingSourceRead suspends repository.get, attempts a different-language retry while PREPARING, then verifies one original EN request; after Stop, ES Retry captures fresh source text. |
| Completed/edited draft and save snapshot | New VM regression keeps completed and owner-edited text, generated title and original source snapshots despite source edits and retry(ES); no new request/job. New actual shell test also changes persisted language, recreates the activity, verifies edited text/request count, saves English title/body/provenance, and checks original note content/time untouched. |
| Real EN/ES output, long map/reduce and immutable native requests | Accepted production Gemma4 same-language-v1 S1-S4 in both languages and operational native records, reused only after relevant source/artifact identity checks below. |

Tests do not require output variation. The UI fake proves request routing and retention, not generated language quality. Same-language physical output supplies the latter; mixed/cross-language translation remains best effort.

## Fresh executed checks

- Startup baseline supplied by planner: PASS19s, C:/Users/JP/AppData/Local/Temp/thoughts-summary-language-resume-baseline.log. Not repeated.
- Git Bash: `timeout 600 bash scripts/gw.sh --offline :app:testDebugUnitTest --tests '*TransformPromptViewModelTest' :app:lintDebug :app:assembleDebugAndroidTest`, raw C:/Users/JP/AppData/Local/Temp/thoughts-summary-language-focused.log, BUILD SUCCESSFUL1m19s. XML app/build/test-results/testDebugUnitTest/TEST-com.thoughts.app.feature.transform.TransformPromptViewModelTest.xml:18tests/0failures/0errors/0skips. Lint app/build/reports/lint-results-debug.txt:0errors/6existing source warnings. Explicit cache mode suppresses online upstream-version checks; no dependency/configuration changes.
- Git Bash: `ANDROID_SERIAL=emulator-5554 timeout 600 bash scripts/gw.sh --offline :app:connectedDebugAndroidTest -Pandroid.injected.device.serial=emulator-5554 -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.transform.SummaryLanguageLifecycleTest,com.thoughts.app.settings.AppLanguageSummaryExecutionTest`, raw C:/Users/JP/AppData/Local/Temp/thoughts-summary-language-device.log, BUILD SUCCESSFUL36s.
- Strict connected XML app/build/outputs/androidTest-results/connected/debug/TEST-Thoughts_Test(AVD) - 17.xml:2tests/0failures/0errors/0skips. New retained-draft case9.130s and existing stopped-retry case4.454s. Disposable Thoughts_Test emulator5554 exclusively assigned after inventory; other5556 untouched. These fixtures clear synthetic library/setup and must not run on the personal phone. Teardown clears test language/notes/setup. No system locale/radio/network-state reads or changes; no physical phone operation.
- No separate screenshot/model/native-network/full-JVM campaign: no production/rendered/runtime graph changes, and focused tasks compile changed tests plus app. No failed test gate remains.

## Reused physical evidence and freshness

- Accepted feature commit473dba7 contains actual physical same-language-v1 production-Hilt outputs and native operational proof reviewed in docs/validations/generation-model-qualification-same-language-v1.md. This work does not infer that the old whole-tree hash equals today's tree.
- reused-physical-sources.tsv records23paths with columns path, accepted473dba7 Git blob, currentHEAD Git blob, current raw-byte SHA256. Every blob pair is identical and the worktree has no modifications on those paths: production inference, summary prompt/generator/request/VM, AI DI, production model pin, actual qualification code/fixture/debug entry, app/build.gradle.kts and version catalog. Existing per-source/multi-stage SummaryRequest.language is therefore unchanged.
- reused-physical-artifacts.tsv records the same identity proof and current raw SHA256 for the frozen fixture asset and production/operational output/native-boundary files. The original host source-manifest file is no longer present; this record uses exact accepted repository blob identity for relevant code, not an unverifiable old raw-byte source hash. Cross-language historical failures remain untouched.
- All8S1-S4 output records were reviewed again: matching-language Friday/viernes, two demos/dos demostraciones, Mira/blue prototype/prototipo azul and seven easels/siete caballetes with separate sources. Long outputs retain declared beginning/middle/end facts. Native operational records show cancellation/closed conversation in each language, original source retained, real EN→ES and ES→EN Retry outputs and completed-draft retention.
- That physical evidence is from phone7ab30a4b, Android16 Snapdragon8Elite on the accepted Gemma4 E2B/LiteRT-LM0.19.1CPU configuration, not a new phone run. Current Settings-to-route behavior changed after qualification and is NOT inferred from that older UI test: fresh emulator tests above and accepted app-language provider checks cover this boundary.

## Remaining gates

Independent validator decides acceptance. ask-ai-grounded-answer and final physical MVP acceptance remain separate. No commit/push/PR publication by implementer; historical stash and earlier failed outputs retained.