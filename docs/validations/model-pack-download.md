# Validation: model-pack-download

- Feature id: `model-pack-download`
- Worktree / branch: `model-pack-download` (`feature/model-pack-download`), extension committed as `3701d5e`
- Original base commit: `f27870d`; extension base: `b760908` (`chore: reopen model-pack-download for real-artifact extension`)
- Spec: `docs/specs/model-pack-download.md`
- Validated on: 2026-11-09 (original slice and extension, independent feature-validator subagent)
- Verdict: **accept** (original slice and extension)

## Extension Revalidation (2026-11-09)

The independent validator accepted the extension on the existing worktree at `b760908` plus the
extension changes. This section supersedes every blank-pin statement in the original-slice record
below, which is kept as history.

- Scope: `ModelPackFormat.TFLITE` added while `LITERTLM`/`TASK` still compile and `TASK` rows remain
  readable; `PinnedModelPacks.PRODUCTION` fully pinned to the public `model-packs-v1` release in
  `Juan-P-L/Thoughts-model-packs`; `model-packs/NOTICE.txt` + `model-packs/GEMMA_TERMS.md` shipped;
  `PinnedModelPacksTest` rewritten for configured pins plus synthetic fail-closed cases;
  `RealModelPackDownloadTest` added and gated on `THOUGHTS_MODEL_REAL_DOWNLOAD=1`.
- Exact pins verified: LLM `gemma3-1b-it-int4.litertlm`, 584,417,280 bytes,
  `1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be`; EMBEDDING
  `embeddinggemma-300M_seq512_mixed-precision.tflite`, `TFLITE`, 179,132,472 bytes,
  `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a`; both HTTPS URLs under
  `https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/` and license
  `Gemma Terms of Use`. `NOTICE.txt` contains the required sentence verbatim.
- Checks run: the validator read the full spec/diff, loaded `feature-validator`, `feature-spec`,
  `testing-setup` and `android-permissions-security`, reran
  `bash scripts/gw.sh :app:testDebugUnitTest --rerun` (29 suites / 199 tests / 0 failures / 0 errors /
  1 skipped; the skip is `RealModelPackDownloadTest` with no download), reran
  `:app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath`
  (no matching dependency), confirmed the scope path guard, `git diff --exit-code --
  app/objectbox-models/default.json` (exit 0) and `git diff --check` (exit 0). It inspected the
  env gate (first action, before temp/client/network), the exact size/SHA-256/`INSTALLED`/monotonic
  progress assertions, and the lazy no-startup graph. It re-confirmed the live hosted assets with
  HTTP `HEAD` (200, exact Content-Length) and re-hashed the cached copies to the pinned digests
  without re-downloading 764 MB.
- Freshness: source edits ended at 00:04:55; `./init.sh` ran at 00:05:40 (`Baseline verification
  passed.`), the opt-in real test at 00:07:15 (`BUILD SUCCESSFUL in 47s`, 1 test / 0 failures, 34.1 s,
  both roles `INSTALLED` with the pinned sizes/SHA-256), and the final default suite at 00:09:28.
- Findings: no Critical, High, or blocking Medium findings. Non-blocking Low notes: the opt-in JUnit
  XML was overwritten by the later default run (the executed-test log and independent HEAD/re-hash
  confirmation remain), this record needed the extension acceptance appended, and HTTPS validation is
  prefix-only (pre-existing; the production client fails closed on unparseable URLs).
- Docs checked: `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md` and
  `docs/risks-and-open-questions.md` no longer claim hosting is undecided or that the embedding pack
  is `.task`; they record the decided hosting, owner-accepted Gemma Terms, shipped notice/terms,
  third-party redistribution risk, and release-tag immutability.
- Historical note: the original-slice checklist row that says `status passing, not accepted` is
  superseded by this extension acceptance; `feature_list.json` records `accepted` with the extension
  evidence.

The sections below document the original slice and are historical where they describe blank pins or a
`.task` embedding artifact.

## Skills loaded

The validator loaded the `feature-validator` skill with `references/validation-rubric.md` and
`references/security-checklist.md`. The spec also names `feature-spec`, `testing-setup`, and
`android-permissions-security`; those skill files were read and applied (no download/HTTP skill exists
under `.agents/skills/`, and no AI-runtime skill applies because this slice loads no model).

## Scope assessment

In scope and present: the pure `PinnedModelPack` / `ModelPackDownloadStatus` / `ModelPackDownloadFailure`
types; the fail-closed `PinnedModelPacks.PRODUCTION` constant; the `domain/download` HTTP port;
`ContentRange` helpers; `FileModelPackFileStore` with app-private paths, 64 KiB streaming SHA-256 and
atomic install; the `HttpURLConnection` production client; `ModelPackDownloader` with progress/events,
Range resume, 200-ignores-Range restart, retry/backoff, storage preflight, checksum/size handling,
cancellation, `verifyInstalled`, and a lazy `ModelDownloadModule`; and the required JVM tests plus a
real-ObjectBox persistence test.

Out of scope and correctly absent: no LLM/LiteRT-LM or MediaPipe load, inference, prompt/transform,
AI readiness state machine, setup UI, Settings entry, strings, navigation, screenshot references,
custom model import UI, model update check, WorkManager/foreground/background execution, new dependency,
or ObjectBox schema/entity/repository change.

## Verification actually run

All Gradle calls were made from Git Bash (`C:\Program Files\Git\bin\bash.exe`) through
`scripts/gw.sh` with redirected logs and a 600 s timeout. Source files were last edited at 22:12;
the recorded implementer evidence is newer than that.

| Check / command | Result | Evidence |
| --- | --- | --- |
| `bash scripts/gw.sh :app:testDebugUnitTest --rerun` (validator rerun) | exit 0; `BUILD SUCCESSFUL in 21s` | fresh XML written 22:21:40: 26 suites / 184 tests / 0 failures / 0 errors / 0 skipped; `build/logs/validator-unit.log` |
| Parsed test XML | pass | `ModelPackDownloaderTest` 18, `DownloadProtocolTest` 5, `FileModelPackFileStoreTest` 6, `PinnedModelPacksTest` 7, `ModelPackDownloadPersistenceTest` 2; all 0 failures / 0 errors |
| `bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath` (validator rerun) | exit 0; `No dependencies matching given input were found`; `BUILD SUCCESSFUL in 11s` | `build/logs/validator-dependency-insight.log` |
| `rg -n 'transport-backend-cct' build/logs/dependencies.log` | no match (exit 1) | tree still resolves `transport-api` 3.0.0 and `transport-runtime` 3.1.0 |
| `aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk` | pass | `INTERNET` exactly once, plus pre-existing `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, dynamic-receiver permission; no broad storage permission |
| Merged-manifest inspection (`app/build/intermediates/merged_manifests/debug/processDebugManifest/AndroidManifest.xml`) | pass | exactly one `INTERNET` node; only `transport-runtime` scheduling components (`JobInfoSchedulerService`, `AlarmManagerSchedulerBroadcastReceiver`, `TransportBackendDiscovery`); no CCT backend component |
| `git diff --exit-code -- app/objectbox-models/default.json` | exit 0 | schema unchanged |
| `git diff --check` | exit 0 | whitespace clean |
| `git status --porcelain` / `git diff --stat` | pass | only the expected feature files; no `res/values*`, `Navigation.kt`, `ui/`, `screenshotTestDefaultDebug/`, `androidTest/`, note, repository, entity, or `libs.versions.toml` change |
| Domain import scan (`rg '^import (android|dagger|java\.net|...)' app/src/main/kotlin/com/thoughts/app/domain`) | no matches (exit 1) | domain stays pure |
| `rg 'ModelPackDownloader|ModelDownloadModule'` in `app/src/main` | only the class and module comment | no startup caller/entry point |
| `feature_list.json` parse | valid | 27 features; `model-pack-download` is `passing` with five evidence entries |

Not rerun, with reason: `./init.sh` (the recorded 22:19 log is newer than the last source edit and
printed `Baseline verification passed.` with `BUILD SUCCESSFUL`; the validator's unit rerun compiled the
affected debug variant), `:app:assembleDebug` (APK built 22:15 after the 22:11 manifest/build edits and
was independently inspected with `aapt2`), and the connected/screenshot suites (this slice adds no UI,
navigation, string, or screenshot reference).

## Spec conformance

### Acceptance scenarios 1-11

| Scenario | Result | Backing evidence |
| --- | --- | --- |
| 1. Fresh download with progress | pass | `ModelPackDownloaderTest.freshDownloadReportsProgressAndInstalls`: one request with no Range, >1 non-decreasing `Downloading` events, `resumedFromBytes = 0`, `Verifying`, `Installed`, `installedAt = 5000`, final bytes correct |
| 2. Resume with HTTP Range | pass | `resumeUsesRangeAndReportsResumedBytes`: pre-seeded 48-byte partial, request `rangeStart = 48`, 206 matching Content-Range, `resumedFromBytes = 48`, final bytes equal the full content |
| 3. Server ignores Range | pass | `serverIgnoringRangeTruncatesAndRewrites`: stale 20-byte partial, 200 full body, final length 128 (proves truncate + rewrite, not concatenation), one request |
| 4. Checksum mismatch is corrupt | pass | `checksumMismatchIsCorruptDeletesPartialAndRestartsFromZero`: `Corrupt(ChecksumMismatch)`, no final, partial deleted, persisted `CORRUPT`, `installedAt` null; next call restarts with no Range |
| 5. Transient failure retries then succeeds | pass | `transientFailuresRetryThenSucceed`: `IOException` then 503 then success; exactly 3 requests; `Retrying(2/3)`, `Retrying(3/3)` with correct reasons |
| 6. Retry exhaustion keeps the partial | pass | `retryExhaustionKeepsPartialAndFails`: 3 requests, 48-byte partial kept, `Failed(Network, 48)`, persisted `FAILED`, no final |
| 7. Storage preflight blocks before network | pass | `storagePreflightBlocksBeforeNetworkAndWritesNothing`: `BlockedInsufficientStorage(required, 0)`, zero requests, zero upserts, no final/partial; `completePartialVerifiesWithZeroExtraSpace` proves a complete partial verifies with zero extra space |
| 8. Cancellation leaves a resumable partial | pass | `cancellationKeepsResumablePartialAndRethrows`: `Cancelled(partialBytes)`, partial kept, persisted `ABSENT`, no final, next call sends Range from the partial and installs |
| 9. Unconfigured manifest fails closed | pass | `unconfiguredOrInvalidManifestFailsClosed`: blank, partial, non-HTTPS, bad-SHA, zero-size, unsafe-name, and blank-version entries all return `NotConfigured` with zero requests and zero upserts |
| 10. Already installed is not re-downloaded | pass | `alreadyInstalledIsNotRedownloaded`, `unverifiedLeftoverFinalIsAdoptedOnlyOnMatch`, `mismatchedLeftoverFinalIsDeletedAndDownloadedAgain`, `missingOrSizeMismatchedFinalIsDowngraded`, `verifyInstalledRehashesWithoutNetwork` |
| 11. Permission and transport audit | pass | independent `dependencyInsight` (no CCT backend), classpath tree (`transport-api`/`transport-runtime` only), merged manifest (one INTERNET, no CCT component), and APK permissions (INTERNET once, no broad storage) |

### Validator Checklist

| Item | Result |
| --- | --- |
| Complete engine: HTTPS, progress, Range resume, partial file, retry/backoff, preflight, streaming SHA-256, atomic verify-before-install, cancellation | pass |
| Deterministic JVM coverage for progress, resume, checksum, retry, preflight, unconfigured manifest, cancellation; no real network/model | pass |
| Injectable pinned manifest; `PinnedModelPacks.PRODUCTION` single documented constant, blank/fail-closed, no invented URL/digest | pass (`PinnedModelPacks.kt:21-44` has blank `sourceUrl`/`sha256`/`sizeBytes`; only validation strings mention HTTPS) |
| `ModelPackRepository`/entity unchanged; only `ModelPack` writes through `upsert`; `default.json` unchanged | pass |
| `INTERNET` exactly once for the download; `transport-backend-cct` absent with command evidence; no broad storage permission | pass |
| No UI, readiness state, Settings entry, strings, navigation, LLM/MediaPipe load, inference, prompt, transform, or model update check | pass |
| Notes unaffected: no startup injection, no background worker, failures confined to download status/`ModelPack` row | pass |
| Durable docs and harness evidence updated; status `passing`, not `accepted` | pass |

## Findings

No Critical, High, or blocking Medium findings. The feature is safe to accept. The following Low
accuracy/test-precision notes are non-blocking:

1. **Low - backoff duration is not asserted.** `ModelPackDownloaderTest` injects a zero-delay
   `RetryPolicy` (`ModelPackDownloaderTest.kt:543-550`), so it proves the `Retrying` events and attempt
   count but not the 1 s / 2 s configured backoff. `RetryPolicy.delayFor` (`ModelPackDownloader.kt:48-52`)
   is implemented but has no direct test. Suggested follow-up: add `DownloadProtocolTest` cases for
   `delayFor(1) == 1000`, `delayFor(2) == 2000`, capped at 8000, and/or a virtual-time retry test.
2. **Low - cancellation rethrow is inferred.** `cancellationKeepsResumablePartialAndRethrows` asserts
   `job.isCancelled` (`ModelPackDownloaderTest.kt:353`), which would also be true if the engine
   swallowed `CancellationException`, because the job was cancelled externally. The implementation does
   rethrow (`ModelPackDownloader.kt:88-90`), but a direct assertion on the thrown
   `CancellationException` would make the contract explicit.
3. **Low - telemetry wording overclaims.** `docs/risks-and-open-questions.md:227` says the residual
   `transport-runtime` classes "have no upload backend and emit no telemetry." The verified fact is that
   `transport-backend-cct` is absent; the spec explicitly says this slice does not prove that every
   MediaPipe event is never emitted. Reword to "have no upload backend in this slice; revalidate
   MediaPipe initialization in `embedding-pipeline`."
4. **Low - "writes nothing when blocked" is slightly imprecise.** `ARCHITECTURE.md:210` and
   `docs/domain-model.md:175` say a blocked preflight writes nothing/leaves things unchanged. The
   persisted row is indeed unchanged and no body bytes are written, but `ModelPackDownloader` may delete
   an oversized partial or a mismatched leftover final before preflight (`ModelPackDownloader.kt:141-149`
   and `:210`), and `usableSpaceBytes()` creates the models directory lazily
   (`FileModelPackFileStore.kt:20,104`). Suggested follow-up: state "leaves the persisted row unchanged
   and writes no body bytes; it may lazily create the models directory or discard an invalid
   partial/final before the preflight."
5. **Low - production client wording.** `docs/technical-discovery.md:140` says error responses are
   "drained/disconnected" immediately; `HttpUrlConnectionModelPackHttpClient.kt:49-55` disconnects
   immediately without draining. Reword to "disconnected immediately."
6. **Low - HTTPS validation is prefix-only.** `PinnedModelPack.validationError` accepts any string
   starting with `https://` (`PinnedModelPack.kt:64`), including a degenerate `https://` with no host.
   Production is blank, and the HTTP client would fail closed on an unparseable URL, so this is not
   exploitable. Suggested follow-up (when release pins are filled): require a parseable URL with a host
   and keep the unit test for the degenerate case.

The production manifest shipping blank is correct for this slice. `PinnedModelPacks.PRODUCTION` has
blank `sourceUrl`/`sha256`/`sizeBytes`, `PinnedModelPacksTest` asserts it is never partial, and
`download` returns `NotConfigured` with zero requests. The release blocker is recorded in the spec,
`docs/risks-and-open-questions.md`, and `PROGRESS.md`.

## Security assessment

Feature-scoped security review found no relevant issues at Critical/High/Medium:

- Secrets/configuration: no committed URL, digest, key, or credential; production pins are blank.
- Input validation/injection: model file names are constrained to one `[A-Za-z0-9._-]+` segment and
  traversal names are rejected (`PinnedModelPack.kt:71-79`, tested); URLs come from the compile-time
  manifest, are HTTPS-only, and the client rejects non-HTTPS before connecting
  (`HttpUrlConnectionModelPackHttpClient.kt:28-31`).
- Data exposure/privacy: model files stay in app-private storage; no notes, user data, analytics, or
  cloud AI is introduced. The network-capable CCT backend is excluded; only non-uploading
  `transport-runtime` scheduling classes remain.
- External services/SSRF: no user-provided URL and no remote manifest; final bytes are SHA-256 pinned,
  so a redirect/MITM cannot install unverified content.
- Dependency/tooling: no new dependency; only the narrow CCT exclusion.
- File uploads/media: partial/final files are size- and digest-verified before install; the partial is
  never loaded as a model.

## Documentation and harness state

The durable docs match the as-built behavior: `ARCHITECTURE.md` (port, engine, file layout, state
mapping, manifest policy, permission/transport rule, lazy startup), `docs/domain-model.md` (download,
resume, corrupt, cancel, preflight, sideload), `docs/technical-discovery.md` (client, Range, digest,
storage, testing, permission), and `docs/risks-and-open-questions.md` (blank-release blocker,
datatransport decision, no-background-execution handoff, ETag/storage risks). `feature_list.json`
records `passing` with implementer evidence; `PROGRESS.md` Session 028 records the same. `init.sh` is
unchanged and remains the standard startup gate. No UI/navigation/screenshot update was needed.

Validator recommendation: persist `accepted` in `feature_list.json` (orchestrator only) and keep the six
Low notes as optional follow-ups. No repair brief is required for acceptance.

## Commands run by the validator

```
git status --porcelain; git diff --stat; git diff -- <reviewed files>
Get-ChildItem app/build/test-results/testDebugUnitTest -Filter *.xml  (parse tests/failures/errors/skipped)
& "C:\Program Files\Git\bin\bash.exe" -c "bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath > build/logs/validator-dependency-insight.log 2>&1"
& "C:\Program Files\Git\bin\bash.exe" -c "bash scripts/gw.sh :app:testDebugUnitTest --rerun > build/logs/validator-unit.log 2>&1"
& "C:\Users\JP\AppData\Local\Android\Sdk\build-tools\37.0.0-rc2\aapt2.exe" dump permissions app\build\outputs\apk\debug\app-debug.apk
rg -n "INTERNET|transport|datatransport|Cct|JobInfoScheduler|TransportBackendDiscovery" <merged manifest>
rg -n "transport-backend-cct" build/logs/dependencies.log
git diff --exit-code -- app/objectbox-models/default.json
git diff --check
git status --porcelain -- app/src/main/res app/src/main/kotlin/com/thoughts/app/ui app/src/main/kotlin/com/thoughts/app/Navigation.kt app/src/screenshotTestDefaultDebug app/src/androidTest
rg -n "^import (android|dagger|java\.net|okhttp|com\.google\.android|com\.thoughts\.app\.ai|com\.thoughts\.app\.data)" app/src/main/kotlin/com/thoughts/app/domain
rg -n "ModelPackDownloader|ModelDownloadModule" app/src/main/kotlin
Get-Content feature_list.json -Raw | ConvertFrom-Json
```
