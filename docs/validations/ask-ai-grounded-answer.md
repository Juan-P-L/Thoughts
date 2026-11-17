# Independent Validation: ask-ai-grounded-answer

- Date: 2026-11-17
- Verdict: **BLOCK**; feature remains `blocked`, without acceptance or commit.
- Reviewer: independent native Codex validator subagent; planner and implementer were separate sequential native agents requested by the owner.
- Target: base `1a3eae61a4f4f167cdea75757d882cf456580452` plus the uncommitted `feature/ask-ai-grounded-answer` worktree, issue #39.
- Contract: `docs/specs/ask-ai-grounded-answer.md`.

## High: real native answers violate grounding acceptance

The final real-model gate executed one test and failed all four semantic cases. Supported Friday/viernes facts produce false refusals. Questions about an absent attendee count produce `2` / `2.` from a note that mentions two demonstrations. The production generator publishes the returned text as a completed answer (`LlmAskAnswerGenerator.kt`, completion path). This violates spec scenarios 1 and 3.

Raw evidence under `C:/Users/JP/AppData/Local/Temp/`:

- `thoughts-grounded-real-capture.log`: final instrumented test failure; process exit zero does not imply test success.
- `thoughts-grounded-evidence/real-final-synthetic-review.txt`: actual synthetic native outputs.
- `thoughts-grounded-evidence/real-final-synthetic-requests.txt`: reconstructed requests via the production generator and real retrieval/repositories, with a recorder engine. This does **not** intercept the actual native invocation.
- `thoughts-grounded-evidence/real-all-metrics.log`: versions, counts and timings.

Reviewed DI, source validation, runtime adapter and real test. Production reaches the real engine and creates a fresh conversation per execution. No additional concrete pipeline bug was identified that would justify promising a direct repair. Neither model capacity nor caching is established as the cause.

## Independently inspected verification

- Reproduced 367-file `app/src` SHA256 `71c80bc41f936e3923b47a91a270deac513d43ad770de108558c9e181d4c3e00` using the canonical path/TAB/file-hash/LF algorithm.
- Raw XML: 440 JVM tests, zero failures/errors, one intentional skip; 56 instrumented tests, zero failures/errors, five real-model opt-in skips; 53 screenshot comparisons, zero failures/errors/skips.
- All nine AskAiTest and nine AppNavigationTest cases were executed. Full device XML is preserved in `thoughts-grounded-evidence/full-device`.
- Lint: zero errors, six existing warnings. Latest affected gate: `thoughts-grounded-repair2-checks.log`; default device gate: `thoughts-grounded-device.log`.
- Reconstructed requests contain the expected source facts, questions and language instructions; independently calculated total estimates 735/749/740/753 are within 2048.
- Visually inspected dark and 320dp/2x source references.
- Schema, dependency, manifest and init guards and `git diff --check` pass. No feature imports of ai/data and no production content logging.
- No Gradle/device rerun: unchanged UI evidence and existing final real failure are sufficient for this verdict.

## Security and documentation

No additional blocking privacy or architecture findings. JSON separates untrusted data; source navigation uses app-owned ids and rechecks availability. Synthetic persistence is restricted to the opt-in test. Harness and risk documentation report the failure honestly. Prompt-only grounding is not a mathematical guarantee.

## Required repair handoff

1. Observe the request/configuration at the actual LlmEngine/native conversation invocation through test-only instrumentation.
2. Compare that boundary with the reconstructed requests; diagnose prompt/runtime behavior before attributing failure to the model.
3. Apply an evidence-based repair while preserving grounding, language, pinned models and the agreed fixtures. Model/retrieval changes are outside this feature scope.
4. Rerun the real bilingual gate: both supported facts and expected sources must pass; both absent counts must return the localized refusal without invented attendees. Do not relax criteria.

The validator did not edit files or mark acceptance. The parent persisted this record and retained `blocked`. No push, PR or merge is authorized or performed.
