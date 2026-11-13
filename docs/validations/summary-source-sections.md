# Validation: summary-source-sections

- Date: 2026-11-13
- Verdict: **accept**, independent Codex validator.
- Base: `64c32e87f28403dc25ed86f4fd712ec048a6811c` plus the reviewed uncommitted feature tree.
- Contract: `docs/specs/summary-source-sections.md`; status at review: `passing`.

## Review and Findings

No Critical, High or Medium finding, and no required repair. The seven spec checklist items
pass. The orchestrator owns persisting acceptance and creating the feature commit.

The production generator processes retained source snapshots sequentially. Short calls accept
exactly one source; oversized input is segmented and mapped/reduced only inside that source.
Every partial is placed into a bounded reduce group; there is no cross-source final synthesis.
Rendered system/user prompt plus output reserve is checked against the existing estimated
context budget. Intermediate input includes rendered instructions. Output caps, a strict
reduction-progress guard and the existing three-level bound prevent oversized/unbounded
reduction; failure aborts the whole job instead of dropping partials or later sources.

Application-owned ordinal/title headings distinguish duplicate titles and retain source order.
Display titles normalize whitespace, bound length and escape Markdown without altering original
provenance snapshots. Incremental body normalization demotes source-level model headings and
neutralizes fence/HTML/setext prefixes. Ordinary prose streams without requiring a newline.
Completed content is the same accumulated stream. Later-source failure produces no Completed
event and the existing ViewModel clears the earlier draft and disables saving. Cancellation
propagates and prevents later requests. Only one successful metrics/completion event covers
the full retained source set; synthetic headings do not trigger first-token timing.

Both template constants are summary-v2. Locale capture/Retry, Navigation, LiteRtLmEngine,
the existing persistence transaction, model pins/dependencies, schema, permissions and backup
remain outside this change. Existing single-source output and supplied-language propagation
remain supported; aggregate multi-source output is not silently truncated.

## Raw Evidence Independently Inspected

| Surface | Result |
| --- | --- |
| Unit XML: app/build/test-results/testDebugUnitTest | 40 suites, 279 tests, 0 failures/errors, 1 intentional real-download skip |
| Screenshot XML: app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results | 4 suites, 38 previews, 0 failures/errors/skips |
| Connected XML: app/build/outputs/androidTest-results/connected/debug | 7 suites, 37 tests, 0 failures/errors, 1 opt-in real-model skip |
| Lint XML: app/build/reports/lint-results-debug.xml | 0 errors, 4 existing warnings |
| Final source-sections-verified.log | BUILD SUCCESSFUL in 2m 46s; 115 tasks |
| Source freshness | 291 app/src files; exact canonical SHA256 match |

Connected evidence identifies emulator-5554, Thoughts_Test Android 17/API 37. Instrumented
coverage includes exact edited multi-source save, ordered source ids/original title snapshots,
discard, and Stop/recreation. JVM coverage checks EN/ES related/unrelated fixtures, mixed long
and short inputs, request isolation/budgets, cancellation, later-source failure, heading safety,
no-newline streaming, stream/completed equality and aggregate output without omitted sources.
Real ObjectBox tests verify accepted Markdown and original unescaped provenance survive save.

The completed and 320 dp/1.3x screenshots were independently viewed: both source sections and
their bullets are readable in the existing editable Markdown field; save/discard remain usable.
No new controls, palette, rendering workflow or accessibility behavior was introduced.

## Freshness and Verification Budget

Canonical app/src SHA256:
`b2682ef7e3f82805e6838f63e46062fc8692938c8ce1c457d13f5283020311d2`.

The validator reproduced the spec's algorithm independently: enumerate app/src, normalize
paths relative to app/src to forward slashes before ordinal sorting; join each path, one space,
and lowercase raw-file SHA256 with LF separators and no final LF; SHA256 the UTF8 manifest.
291 files matched. This fingerprint includes the final two-source Stop-fixture count repair.

No Gradle gate was rerun. Current raw reports, matched fingerprint, reviewed source/test diff
and final successful log provide adequate fresh evidence; repeating the full gate would not
resolve an outstanding uncertainty. The earlier failure and one-assertion fixture repair are
recorded transparently in spec/progress. Startup remains the existing real non-blocking gate.

## Security, Architecture and Documentation

The feature-scoped security checklist found no blocking regression. No new external calls,
secrets, permissions, dependencies or file paths were added. Logs contain numeric metrics,
not note text/questions. Generated content remains an editable draft until the existing save
transaction; title display escaping does not mutate provenance. The debug-only fake is used
only for structural UI wiring, with the existing non-exported/release-excluded host unchanged.

AI prompting/formatting remains inside ai behind existing domain interfaces. Durable
architecture/domain/technical/risk docs describe source isolation and increased sequential
latency/output scaling without promising new performance targets. The selected feature alone
advances to passing; accepted records and adjacent language work remain unchanged.

## Spec Checklist

- [x] Ordered app-owned identity and safe headings for every retained multi-note source.
- [x] No model request combines distinct source bodies or partials.
- [x] Long input stays within estimated budgets; no silent source/partial loss or hidden failure.
- [x] Streaming/completion, cancellation, metrics and existing save/provenance are coherent.
- [x] Prompt versions match; locale capture/runtime/schema are unchanged.
- [x] Current raw evidence supports structural/UI/persistence claims; semantic-quality limits are explicit.
- [x] Durable docs and selected-feature state are consistent; accepted history is preserved.

## Quality Boundary

Real-model semantic QA is **UNRUN** because the discovered emulator has no provisioned model.
No model was downloaded or sideloaded. Fake-engine fixtures prove source isolation, formatting,
budget/cancellation handling and persistence wiring; they do not prove generated factual
quality or eliminate hallucinations. Spanish/English expected-fact/source review with real
models on a compatible physical phone remains the final mvp-offline-acceptance gate.

This verdict accepts the scoped implementation and its structural contract, not that final
physical-device/model-quality gate. No implementation repair or test rerun is required.
