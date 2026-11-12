# Validation: summarize-only-transform

- Date: 2026-11-12
- Verdict: **accept** (independent Codex validator)
- Target: uncommitted feature worktree based on `0cf3f87`; spec `docs/specs/summarize-only-transform.md`.
- Feature status at review: `passing`; the orchestrator owns the transition to `accepted` and the commit.

## Scope and Correctness

The reachable Transform picker has no preset chooser or mutable preset state. Its handoff always
uses `summarize`, preserving rendered source order, selection pruning, count, readiness gating,
back navigation and entry-scoped state. English/Spanish primary-action copy names Summarize/Resumir.
Historical preset identifiers and defensive unsupported-route rendering remain readable.

The production composition root accepts an optional domain-generator override but defaults to the
unchanged AiEntryPoint generator. MainActivity still calls ThoughtsApp without an override.
The fake host and generator live only in src/debug, declared non-exported; AndroidTest uses the
existing v2 Compose rule and real repositories. Recreation supplies the fake again before a new
prompt is created. No mutable global, intent extra, runtime dependency, schema, prompt, inference,
language, Ask AI, recovery or backup change was introduced.

## Evidence Independently Inspected

| Evidence | Result |
| --- | --- |
| Startup log `/tmp/summarize-only-baseline.log` | Baseline passed; 18 s |
| Unit XML `app/build/test-results/testDebugUnitTest` | 39 suites, 268 tests, 0 failures/errors, 1 intentional skip |
| Screenshot comparison XML `app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results` | 4 suites, 38 previews, 0 failures/errors |
| Focused connected log `/tmp/summarize-only-focused.log` | Navigation/Transform 18 tests passed after test-host repair |
| Full connected XML `app/build/outputs/androidTest-results/connected/debug` | 7 suites, 36 tests, 0 failures/errors, 1 opt-in real-model skip |
| Final log `/tmp/summarize-only-final.log` | BUILD SUCCESSFUL in 3m 26s |
| Lint XML `app/build/reports/lint-results-debug.xml` | 0 errors, 4 existing warnings, no feature warning |
| Debug merged manifest | SummaryTestActivity present with exported=false |
| Release merged manifest | SummaryTestActivity absent |
| Current source fingerprint | Exact match to recorded 288-file app/src tree |

Connected evidence is from Thoughts_Test AVD, Android 17/API 37, emulator-5554. The nine Transform
tests cover absence of deferred controls, selection/handoff/back, filter independence, deletion
pruning, edited save with AI provenance, discard, and Stop after recreation. The nine navigation
tests exercise the same fake-backed composition root. RealSummaryDeviceTest remains opt-in and
was intentionally skipped. Default tests neither download nor load a real model.

The narrow 320 dp/1.3x reference PNG was independently viewed: no deferred controls, readable
selection/action labels, and no clipped action dock. Screenshot source changes and the renamed
SelectedPreview reference were reviewed; the obsolete KeyInsights reference was removed.

## Freshness and Verification Budget

Final app/src tree fingerprint:
`9d52b517a3148ddc10e7c8d5938eecca1db11eec26962babb578e227bfe099fe` (288 files).

The validator independently reproduced this digest using the implementer's exact algorithm:
PowerShell `Sort-Object` on the absolute `rg --files <worktree>/app/src` paths, then each path
relative to app/src with slash normalization plus a space and its lowercase raw-file SHA256;
join with LF without a trailing LF and SHA256 the UTF8 manifest. Sorting is the PowerShell
culture-aware order before normalization, not an ordinal path sort. Different manifest-format
or sorting choices produce different digests and were not evidence of source staleness.

No Gradle gate was rerun: raw reports, logs, current source/test state and the matched fingerprint
were sufficient. Unit/rendering source and fixtures were unchanged after their successful runs;
the later debug-host repair was freshly compiled and exercised by the final connected run.
The initial test-APK process-launch failure is recorded transparently in the spec/progress.
The repaired debug-only seam satisfies the original isolation and recreation requirements.

## Security, Architecture, and Documentation

The feature-scoped security checklist found no relevant blocking issue. The test host is
non-exported and excluded from release. There are no new secrets, external calls, permissions,
storage paths or data exposure; save operations retain the existing draft/review/provenance path.
Stateless screen/stateful route and domain-port boundaries remain intact.

Architecture, design, domain/technical/risk guidance and progress describe the new picker and
test-isolation seam while leaving source-section/language improvements unfinished. The startup
script remains a real non-blocking Gradle verification gate. Parent scope checks confirm clean
diff formatting and unchanged schema, build dependencies, production manifest and init.sh.

## Spec Checklist

- [x] Deferred controls absent; reachable handoff is Summarize only.
- [x] Selection/readiness/back/recreation and draft save/discard/Stop retain behavior.
- [x] Default navigation/selection tests are deterministic and model-free after recreation.
- [x] Production generator remains the default; debug host is inaccessible externally and absent from release.
- [x] Raw evidence matches the current relevant source/test state; screenshots are current.
- [x] Durable docs describe implemented behavior without claiming later features complete.
- [x] Only the selected feature advanced to passing before independent review.

No Critical, High or Medium finding; no required repair brief. The orchestrator may persist
acceptance, commit the selected feature, and publish its PR. Physical-device AI-quality
acceptance and future source-section/language work remain outside this feature.
