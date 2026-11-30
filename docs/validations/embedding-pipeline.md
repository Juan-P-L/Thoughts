# Independent Validation: embedding-pipeline

- Date: 2026-11-15.
- Verdict: **ACCEPT**, by the independent Codex validator, persisted by the orchestrator.
- Target: `feature/embedding-pipeline`, base `9d165e5`, effective contract in `docs/specs/embedding-pipeline.md` including its repair amendments.
- Accepted source/build fingerprint: 322 files, SHA256 `7062af9e53ac3adb19b4b9ac2af3221c0cca6b4bd4574e89570f648ff4d8b2c3`.

The validator reviewed AGENTS, relevant skills, the validation/security rubrics, the complete tracked/untracked inventory, implementation, tests, documentation and raw evidence. It made no source changes and ran no duplicate Gradle or ADB commands. There are no outstanding findings that prevent acceptance.

## Findings and repair

The initial independent review found that a single runner parameter conflated the vector-family id and the installed pack version. The implementation now stores `embeddinggemma-300m` in `Embedding.modelId` and the compiled pin version `embeddinggemma-300m-task-v1` in the index manifest. Regressions exercise the production provider, real ObjectBox persistence/reopening and Android repositories with a fake embedder. The earlier test that asserted the conflation was replaced.

The validator confirmed document/query formatting, estimated input limits, vector validation, guarded state transitions, supersession/cancellation, pack preflight preserving CHUNKED, bounded KEEP backlog dispatch and three independent attempts. Architecture and security boundaries hold: no additional permissions, secrets or note-content logging; inference remains local and the CCT upload backend remains excluded.

The build-only factory transformation selects the existing dummy logger, preserves the public ABI and fails if the expected method/call shape changes. The official TASK supplies the required tokenizer while retaining byte-identical historical TFLite weights. These supporting changes and the six preview metadata reference updates are explicitly documented in the spec. The validator inspected all six images.

## Evidence and freshness

| Check | Inspected result |
| --- | --- |
| Fresh JVM after identity repair | 45 suites, 319 tests, zero failures/errors, one intentional real-download skip |
| Fresh focused Android repair suite | 6 tests, zero failures/errors/skips, Thoughts_Test `emulator-5554`, Android 17/API 37 |
| Earlier full connected suite | 43 tests, zero failures/errors, two intentional opt-in skips; raw XML/logcats archived before the focused run |
| Screenshot comparison | 38 tests, every diffPercent 0.0; six references updated for pack version/size only |
| Build logic | Three real-AAR/fail-closed tests passing |
| Lint | Zero errors, four existing warnings |
| Native real model | One executed PASS; document/query 768 finite floats, repeated cosine 1.00000, load 488 ms |
| Runtime/build guards | CCT absent, debug/release transformations completed, preserved factory descriptor, exactly one Dummy invocation and no Proto/remote invocation |
| Repository guards | Schema unchanged, generated backup removed, diff whitespace clean, prior accepted feature records preserved |

Fresh repair command, with a 600-second timeout and redirected log:

```sh
ANDROID_SERIAL=emulator-5554 timeout 600 bash scripts/gw.sh :app:testDebugUnitTest :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.ai.EmbeddingWorkSchedulingTest
```

The validator independently recalculated all current hashes and confirmed exactly five changed runner/provider/test files relative to fingerprint `6ae1b75a259055ca78ef6a3a3caca8582d4ba6514972bda92df6e0be620121c9`; the other 317 files are byte-identical. It also reconstructed the earlier EOF-only mapping from `5f07fb8f4d841402e159f98fd197c4972e1beb5f935964edad65f3c548a26ba0`. Reused results apply only to unchanged components; fresh unit/device evidence establishes the semantic repair.

Local raw evidence on the validation host (`/tmp` in Git Bash maps to `C:/Users/JP/AppData/Local/Temp`):

- `embedding-codex-identity-gate.log` and `embedding-codex-identity-evidence/`: fresh reports, fingerprint and five-file delta.
- `embedding-codex-final-gate.log`, `embedding-codex-evidence/prior-connected/`, screenshot/buildSrc/lint XML under the worktree build outputs.
- `embedding-codex-real-final.log`, `embedding-codex-real-final-logcat.log`, and `embedding-codex-evidence/factory-*.javap.txt`.

The TASK itself was independently hashed and inspected: 183816181 bytes, SHA256 `913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad`. Its model, tokenizer and manifest match the documented content. No baseline/full-gate repetition was needed after the repair because scope and freshness were established directly.

## Handoff and limits

Run `./init.sh` from the feature worktree to verify startup. With both model packs installed, creating/editing a non-blank note schedules chunking and embeddings and eventually marks it Indexed. Ask readiness becomes reachable; retrieval and grounded answers remain later features.

Physical bilingual airplane-mode MVP acceptance remains pending. Estimated token budgeting, bounded backlog coverage, full recovery/rebuild, upstream bytecode coupling and LLM/embedder coexistence retain their documented limits. The orchestrator owns acceptance persistence and the local Conventional Commit; publication and merging are outside this execute run.
