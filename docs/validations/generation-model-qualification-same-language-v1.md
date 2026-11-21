# Generation model qualification (same-language-v1): independent validation

- Verdict: **ACCEPT**. The resumed same-language English/Spanish contract is satisfied on the declared physical evidence; the earlier cross-language BLOCK record remains preserved as historical evidence and is not a verdict on this resumed contract.
- Reviewed 2026-11-21, base `9b9a37e` plus the final uncommitted feature working tree. Issue #50, branch `feature/generation-model-qualification`.
- Independently reproduced the final 426-file `app/src` canonical SHA256 `2c55a2133e5b74e55c545dadf824e925dc49629cc44c6dcb8892a18545d575bf` (ordinal slash paths; path+TAB+lowercase file SHA256+LF; UTF-8 no BOM outer hash). The recorded manifest verifies every listed file, and the final working tree contains that exact content.

## Evidence independently inspected

- Frozen fixture: `same-language-v1-fixture.json` and the identical androidTest asset both hash to `39bce97150449f87841dd27991b30377c8d7331aeb2d514de0ca1329c2b7bf55`, matching the recorded contract. Existing cross-language fixtures, raw JSONL and the prior BLOCK evaluation were left untouched.
- Production outputs: `production-results.jsonl` is byte-identical to the raw device capture. All 14 nonempty Ask cases return the declared fact and expected source in the matching language; both absent-count and unrelated-soup cases return the exact localized refusal with no answer sources; both empty-corpus cases refuse without a generation stage. All eight S1-S4 summaries preserve the declared facts, matching language and per-source sections, including the S4 long-input map/reduce path.
- Native boundary: `production-native-boundary.jsonl` is byte-identical to the raw capture and contains 136 real create/send/cancel/close records across 34 conversations. It shows the actual production prompts/context, `SamplerConfig(topK=10, topP=0.95, temperature=0.0, seed=0)`, and the expected model default template. C-unrelated supplied the existing studio note as nonempty context before refusing.
- Integration: the production pin is the owner-selected `gemma-4-e2b-it` artifact, 2,588,147,712 bytes, SHA256 `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c`, immutable official revision `2e12bfd869b2962984f97a1f2a26807316d534cc`, Apache License 2.0. The production downloader adopted the already-verified file with zero HTTP attempts; the historical Gemma3 metadata no longer matches the pin and startup verification exposes an actionable re-download instead of using it. EmbeddingGemma, runtime, index stack and Hilt wiring remain unchanged.
- Operational proof: `operational-results.jsonl` and its boundary are byte-identical to the raw run. Strict instrumentation result is `OK (1 test)` in 9.386s: actual Spanish UI answer and source opening into the real editor, native cancellation/closure in EN and ES, real Retry EN-to-ES and ES-to-EN, and retention of running/draft snapshots.
- Host evidence: current JVM XML 486 tests, 0 failures/errors, 1 existing intentional skip; screenshot comparison 72 passed, 0 failed; lint 0 errors, 22 warnings (6 existing source + 16 dependency-version notices). I reran only `:app:lintDebug` because the recorded lint predated the final test-only operational/debug changes; the final tree passes with the same result. `git diff --check` passes and no model weights, APK or generated schema were added to the change set.
- No device or radio operation was repeated during validation. Owner-confirmed airplane mode is recorded separately from historical measured control evidence, and no connectivity state was read or mutated.

## Scope, security and documentation

- Release code has a no-op `NativeLlmTestObserver`; the qualification entry point and capture paths are debug-only. No cloud inference, model picker, new permission, note-content logging, automatic cleanup of owner data or model-file publication was introduced.
- The fixture run used only owned synthetic notes/chunks/vectors, restored the original index manifest and verified original note bodies/titles/timestamps. Historical owner model files and host cache remain intact.
- Current durable docs state the integrated pin, storage/license guidance and qualification limits. The earlier ARCHITECTURE/PROGRESS sections that describe the pre-integration bounded experiment are chronological history and are explicitly superseded by the current configuration section.
- No Critical, High or Medium finding remains. Residual notes: the 2.59GB Hugging Face network transfer was not repeated on the phone by design (verified cached bytes were adopted through the production downloader; immutable URL/pin and generic downloader tests cover the mechanics), and no final peak-memory claim is made.

## Follow-up

The parent may now persist `accepted`, update the harness and create the feature commit after owner authorization. Push/PR are not authorized by this validation. Original `ask-ai-grounded-answer`, `summary-language-per-execution`, `app-language-and-ai-guidance` and final physical MVP acceptance remain separate gates.
