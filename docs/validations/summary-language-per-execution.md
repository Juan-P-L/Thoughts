# Validation: summary-language-per-execution

- Independent verdict: **accept**.
- Review date: 2026-11-14 (client Europe/Madrid); implementation tests were run on 2026-11-13.
- Base: `6be5f2a38628c8a1804a355585d799de7b90e307` plus reviewed feature working tree.
- Spec: `docs/specs/summary-language-per-execution.md`; status at review: `passing`.

## Findings and Correctness

No Critical, High or Medium finding, and no required implementation repair. All nine
spec checklist items pass. The orchestrator owns acceptance persistence, commit and PR.

The retained ViewModel defect was reproduced before the fix: preserved RED XML records
`retryAfterUiLanguageChangeUsesCurrentLanguageRatherThanRetainedConstructor`, one failure,
expected es / actual en. This establishes stale execution-state reuse, not a model cache defect.

Navigation continues to read observable effective UI language and localized plural title.
The route now receives current values and passes them directly in its Retry callback; it does
not rely on an old ViewModel factory closure. There is no locale-based ViewModel/navigation
key, restart effect or automatic regeneration. New entries retain normal factory initialization.

The ViewModel captures a private immutable language/title pair synchronously at initial
construction or a valid Retry, before asynchronous source loading. Each launched coroutine
receives that pair explicitly. Retry reloads current sources; existing in-flight requests,
source snapshots, completed/edited drafts and save titles remain execution-bound. Save copies
the execution title before its asynchronous persistence call. Invalid Retry during active or
completed work is ignored without retargeting the draft.

Generator/prompt/runtime/cache/model behavior remains unchanged. Summary-v2 isolation,
provenance and cancellation remain intact. Tests capture new requests/jobs independently
of output text; identical valid fake text across language changes is accepted.

## Evidence Independently Inspected

| Surface | Actual result |
| --- | --- |
| Preserved RED TransformPromptViewModelTest XML | 1 test, expected es / actual en before fix |
| Unit XML `app/build/test-results/testDebugUnitTest` | 40 suites, 285 tests, 0 failures/errors, 1 intentional download-test skip |
| Screenshot comparison XML | 4 suites, 38 previews, 0 failures/errors/skips |
| Final connected XML | 8 suites, 42 tests, 0 failures/errors, 1 intentional real-model skip |
| Lint XML | 0 errors, 5 warnings |
| `/tmp/language-connected-final.log` | BUILD SUCCESSFUL in 6m 8s; 80 tasks |
| Canonical source fingerprint | Exact match, 292 app/src files |

TransformPromptViewModelTest has 19 tests; LlmSummaryGeneratorTest has 13. Gated source
loading tests establish action-time capture for initial and retried executions. Both stopped
and failed Retry paths refresh language and sources in both directions; request/job counts
and saved title/content/provenance are asserted. The generator language regression checks
all source/map/reduce/final request stages under en and es without changing production prompts.

Five SummaryLanguageTest cases exercise the real navigation/route with scoped localized
Compose resources and captured fake requests. They assert the displayed Retry/Stop/Save
labels, EN-to-ES and ES-to-EN request changes, new-entry invocation counts, absence of
locale-only/recreation reruns, stable active sections/edited drafts, and the original title
and source provenance when saving after a locale change. Existing navigation9/Transform10
also pass. Evidence identifies assigned Thoughts_Test emulator-5554, Android17/API37.

## Freshness and Verification Budget

Independently reproduced the canonical 292-file app/src SHA256:
`5d68b0db7b274218c0c7be4b9916f7cd8e5eb53675d652223516de4b3c9e0f54`.
Paths are relative to app/src, slash-normalized before ordinal sorting; each line contains
path, one space and lowercase raw-file SHA256. Manifest lines are LF-separated without
a final LF; SHA256 is computed over BOM-free UTF8. The digest includes the final AndroidTest
substring-matcher repair and matches the recorded current state exactly.

No Gradle task was rerun by the validator: raw reports/logs, current code/diff and exact
source fingerprint are adequate. Final connected evidence freshly compiles/exercises the
AndroidTest-only matcher repair. Main/unit source was unchanged after its passing run.
Earlier lint/screenshots remain valid because only AndroidTest assertion flags changed
after those successful tasks; rendering resources, fixtures and warning locations did not.
The prior support/matcher failures and insufficient first repair are documented honestly.

## Security, Architecture and Documentation

The feature-scoped security checklist found no blocking issue. The production seam passes
language/title data only; it adds no global mutable configuration, external calls, permissions,
schema, secrets, logging payload or accessible runtime bypass. The existing fake host remains
debug-only/non-exported and excluded from release. Its locale override creates a local
configuration context and scoped CompositionLocal values, never changing device/global
locale or base resources; teardown clears it and asserts Locale.getDefault is unchanged.

The fifth lint warning, AppBundleLocaleChanges, is new but confined to that debug support.
It is transparently recorded; the release application has no corresponding language-switch
feature or host. Four other warnings are pre-existing. No production Play Core dependency
or bundle configuration change is warranted for this instrumentation-only override.

Domain/technical/risk/architecture documentation describes the proven state boundary and
execution snapshots without alleging cache failure or claiming real-model quality. Only
the selected feature advances to passing; accepted records remain historical evidence.

## Spec Checklist

- [x] Named base/fingerprint and preserved failing regression followed by passing evidence.
- [x] Actual en/es request captures and invocation counts for new sessions and Retry.
- [x] Stop/failure and both language directions covered.
- [x] Locale change/recreation preserves running and completed/edited drafts without rerun.
- [x] Source snapshots, generated title, summary-v2, save/provenance and cancellation preserved.
- [x] Generator stage-language propagation checked; no cache or output-diversity workaround.
- [x] Raw unit/connected/lint evidence is fresh; default checks remain model-free.
- [x] Locale overrides are scoped/restored, assigned emulator evidence identified, quality gap explicit.
- [x] Selected-feature state and durable docs are consistent; independent verdict supplied here.

## Remaining Quality Boundary

Real-model language compliance and semantic QA remain **UNRUN**: the assigned emulator
has no provisioned model. No model download/sideload or physical-device test occurred.
Fakes demonstrate effective-locale propagation and state/request behavior, not model
obedience or factual quality. The compatible physical-phone EN/ES review remains in
`mvp-offline-acceptance`; this verdict does not close that final product-quality gate.
