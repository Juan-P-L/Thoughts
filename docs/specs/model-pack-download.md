# Feature Implementation Spec: Download and verify model packs

## Source Feature

- `id`: `model-pack-download`
- `area`: `ai-setup`
- `depends_on`: `app-navigation-shell` (satisfied: `accepted`)
- `status`: `in_progress` at extension planning time (feature was independently accepted on
  2026-11-09; this extension replaces the blank release pins and adds an opt-in real-download test).
- `source`: `feature_list.json`
- Worktree revision: existing `feature/model-pack-download` worktree at `b760908`; do not create a
  new feature, issue, branch, or PR.

## Relevant Skills

- Planner loaded: `feature-spec`, `testing-setup`, `android-permissions-security`.
- Implementer and validator must load: `feature-spec`, `testing-setup`, `android-permissions-security`.
- No download/HTTP skill exists under `.agents/skills/`; do not load `litert-lm`, MediaPipe, or other AI
  runtime skills because this extension still does not load or run a model. The opt-in test exercises
  only the HTTP client, file store, and downloader.

## Intent

Implement the complete, resumable model-pack download engine and its verification gate, with a
compile-time pinned manifest that is injectable for tests. The engine must download over HTTPS to
app-private storage, resume with HTTP Range, report progress, enforce a storage preflight, retry
transient failures with backoff, verify the exact size and SHA-256 by streaming the file, and install
the verified file atomically. Notes must stay fully usable whether the download is skipped,
cancelled, blocked, or fails.

This is the engine required by `ai-readiness-states`; it does not add the setup screen, the readiness
state machine, model loading, or inference.

The extension completes the previously accepted engine: the two production entries are filled with
the real Gemma 3 1B IT INT4 QAT and EmbeddingGemma 300M packs hosted in the project-controlled public
GitHub Release `model-packs-v1`; the embedding pack uses the real `.tflite` artifact and a new
`ModelPackFormat.TFLITE`; the Gemma notice and terms are committed; and an environment-gated JVM test
downloads and verifies both real artifacts end to end without changing the default test suite.

## Scope

- A `PinnedModelPack` manifest entry per role (`LLM`, `EMBEDDING`) with URL, SHA-256, and size.
- One documented production constant, `PinnedModelPacks.PRODUCTION`, fully pinned to the verified
  `model-packs-v1` release artifacts; validation stays fail-closed for synthetic partial entries.
- `ModelPackFormat.TFLITE` for the embedding pack; keep `LITERTLM` and `TASK` compiling.
- An injectable HTTP port, tested with deterministic fake HTTP clients on the JVM; no MockWebServer
  and no new dependency.
- Resumable ranged download to `<external-app-files>/models/<fileName>` with a `<fileName>.part`
  partial file.
- Storage preflight against the app-private models directory's usable space.
- Streaming SHA-256 verification and atomic verification-before-install.
- Observable status/events: progress, resume, retry, verifying, installed, corrupt, failed,
  cancelled, blocked, not configured.
- Ship `model-packs/NOTICE.txt` with the required Gemma notice and `model-packs/GEMMA_TERMS.md`;
  document that `ai-readiness-states` must show license acceptance plus a link/notice before the
  first download. No UI in this slice.
- An opt-in JVM test that uses the production HTTP client, file store, and downloader to download
  both hosted packs, assert exact size/SHA-256/`INSTALLED`, and delete the files. It is skipped
  unless `THOUGHTS_MODEL_REAL_DOWNLOAD=1`; the default unit suite must never download a model.
- Reintroduce `android.permission.INTERNET` for the one-time download only (already done).
- Exclude the network-capable `transport-backend-cct` artifact from the MediaPipe telemetry chain
  (already done; unchanged by this extension).
- No new UI, no EN/ES strings, no settings entry (owned by `ai-readiness-states`).

## Non-Goals

- Loading LiteRT-LM or MediaPipe, model warm-up, inference, prompts, or transforms.
- The AI Readiness state machine, setup UI, progress UI, retry button, license-acceptance UI, or
  Settings "Models" entry. The license gate is specified as a handoff for `ai-readiness-states`.
- A remote manifest fetch, model update checks, version negotiation, or custom model import UI.
- WorkManager, a foreground service, notifications, or background execution; the engine is a
  cancellable suspend API with resumable on-disk state. The caller owns the lifecycle.
- Changing `ModelPack` fields, `ModelPackEntity`, `ModelPackRepository`, or
  `app/objectbox-models/default.json`. The new `TFLITE` enum name is persisted as a string; no
  entity, column, or schema change is needed.
- Changing notes, indexing, retrieval, backups, navigation, strings, screenshots, dependencies, or
  `INTERNET`/`transport-backend-cct` handling. No runtime network call is added outside the existing
  model download.
- Proving that every MediaPipe/datatransport event is never emitted. This slice proves the only
  network-capable transport backend is absent from the runtime classpath and merged manifest.

## Job Story

When I choose to enable on-device AI, I want the app to download the pinned model file safely and
resumably, so that a slow connection, a killed process, or a bad transfer cannot corrupt the model,
waste the whole download, or affect my notes.

## Users And Permissions

- The local device user: grants no runtime permission; `INTERNET` is an install-time normal
  permission used only by the download engine. Before the first download, the future setup UI must
  show the Gemma license acceptance and a link/notice; the owner has accepted the Gemma Terms for
  this project's redistribution.
- No account, backend, analytics, or cloud AI is introduced.
- Notes features remain available even when the engine is never called, blocked, cancelled, or fails.

## Definitions And Domain

| Term | Meaning |
| --- | --- |
| `PinnedModelPack` | Compile-time download spec for one role: runtime, format, version, fileName, size, SHA-256, HTTPS URL, license. Not fetched remotely. |
| Production manifest | `PinnedModelPacks.PRODUCTION`, the single source of the verified `model-packs-v1` URLs, SHA-256 digests, and exact sizes. |
| Release tag | `model-packs-v1` in `Juan-P-L/Thoughts-model-packs`; immutable asset set for the current pins. |
| Notice | `model-packs/NOTICE.txt` plus `model-packs/GEMMA_TERMS.md`; the Gemma notice must appear verbatim before any download UI is accepted. |
| Partial file | `models/<fileName>.part`; the resumable body. Never loaded as a model. |
| Final file | `models/<fileName>`; only created after size and SHA-256 match. |
| Installed | `ModelPackState.INSTALLED` with a final file and `installedAt` set. |
| Download session | One `download(role)` call. Serialized by the engine; cancellable by its caller. |
| Corrupt | Size/SHA mismatch or server/manifest drift; the partial is deleted and the pack must be downloaded again. |
| Failed | Transient retries exhausted or a fatal HTTP error; the partial is kept for a later resume. |

Mapping to the existing `ModelPackState` (no enum change):

| Engine moment | Persisted state |
| --- | --- |
| Session starts | `DOWNLOADING` |
| Hash verification starts | `VERIFYING` |
| Verified and installed | `INSTALLED`, `installedAt = clock()` |
| Size/SHA mismatch, overshoot, server total disagreement | `CORRUPT`, partial deleted |
| Retries exhausted or fatal 4xx | `FAILED`, partial kept |
| Cancelled | `ABSENT` (or keep `INSTALLED` if a valid installed file already exists) |
| Preflight blocked | unchanged; no network, no partial write |
| Synthetic manifest entry blank/invalid | unchanged; `NOT_CONFIGURED` status |

## Acceptance Scenarios

### Scenario 1: Fresh download with progress

Given a configured pinned pack, enough app-private space, and no partial file
When `download(role)` runs
Then the engine persists `DOWNLOADING`, sends one HTTPS request without `Range`, emits increasing
`Downloading(bytesDownloaded, totalBytes, resumedFromBytes = 0)` statuses, persists `VERIFYING`,
streams the SHA-256, atomically renames the verified `.part` file, persists `INSTALLED` with
`installedAt`, and returns the installed `ModelPack`.

### Scenario 2: Resume with HTTP Range

Given a `.part` file with N bytes and the same pinned size
When `download(role)` runs
Then the request contains `Range: bytes=N-`, a `206` response with a matching `Content-Range` appends
after the existing bytes, and progress reports `resumedFromBytes = N`.

### Scenario 3: Server ignores Range

Given a nonzero partial file
When the server answers the ranged request with `200` and the full body
Then the engine truncates the partial to zero, rewrites the whole body once, and does not concatenate
old and new bytes.

### Scenario 4: Checksum mismatch is corrupt, not installed

Given a completed body whose bytes do not match the pinned SHA-256
When verification runs
Then the engine deletes the partial, never creates the final file, persists `CORRUPT`, clears
`installedAt`, emits `Corrupt(ChecksumMismatch)`, and returns a corrupt result. A later
`download(role)` starts from zero because the bad partial is gone.

### Scenario 5: Transient failure retries then succeeds

Given the first two attempts fail with `IOException`/`503`
When the third attempt returns the correct bytes
Then the engine emits `Retrying` with the next attempt number, uses the configured backoff, and
finishes `INSTALLED`; the test fake observes exactly three requests.

### Scenario 6: Retry exhaustion keeps the partial

Given every attempt fails transiently
When `maxAttempts` is exhausted
Then the engine persists `FAILED`, emits `Failed(Network/Http, partialBytes > 0)`, keeps the partial
for a future resume, and never creates the final file.

### Scenario 7: Storage preflight blocks before network

Given usable app-private space below `remainingBytes + SAFETY_MARGIN_BYTES`
When `download(role)` runs
Then the engine emits `BlockedInsufficientStorage(required, available)`, sends zero HTTP requests,
writes no bytes, and leaves the persisted state unchanged.

### Scenario 8: Cancellation leaves a resumable partial and notes usable

Given a download is streaming
When the caller cancels the coroutine
Then the engine emits `Cancelled(partialBytes)`, keeps the partial, persists `ABSENT` (unless a
valid installed file already exists), rethrows `CancellationException`, and does not touch notes.

### Scenario 9: Synthetic unconfigured manifest fails closed

Given a synthetic pinned entry with a blank URL, blank SHA-256, zero size, non-HTTPS URL, bad hash,
or unsafe fileName (not a `PinnedModelPacks.PRODUCTION` entry, which is now fully pinned)
When `download(role)` is requested
Then the engine returns `NotConfigured` and sends zero HTTP requests. No invented URL is ever used.

### Scenario 10: Already installed is not re-downloaded

Given `INSTALLED` with a final file whose length equals the pinned size
When `download(role)` runs
Then the engine returns `AlreadyInstalled` with zero HTTP requests. An unverified leftover final
file is hashed first; it is adopted only on a match and deleted on a mismatch. `verifyInstalled(role)`
is the explicit full SHA-256 re-check for a sideloaded or suspicious file.

### Scenario 11: Permission and transport audit

Given the built debug APK and resolved runtime classpath
When the merged manifest/permissions and dependency graph are inspected
Then `android.permission.INTERNET` is present exactly once for the download, and
`com.google.android.datatransport:transport-backend-cct` is absent.

### Scenario 12: Production pins are the verified release artifacts

Given the project-controlled public GitHub Release `model-packs-v1` in
`Juan-P-L/Thoughts-model-packs`
When `PinnedModelPacksTest` runs and `PinnedModelPacks.PRODUCTION` is inspected
Then both entries are fully configured and exactly equal to:

| Role | Format | File name | Size (bytes) | SHA-256 | URL |
| --- | --- | --- | --- | --- | --- |
| `LLM` | `LITERTLM` | `gemma3-1b-it-int4.litertlm` | `584417280` | `1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be` | `https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/gemma3-1b-it-int4.litertlm` |
| `EMBEDDING` | `TFLITE` | `embeddinggemma-300M_seq512_mixed-precision.tflite` | `179132472` | `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a` | `https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/embeddinggemma-300M_seq512_mixed-precision.tflite` |

The LLM entry uses runtime `LITERT_LM` and version `gemma-3-1b-it-int4-qat`; the embedding entry
uses runtime `MEDIAPIPE_TEXT` and version `embeddinggemma-300m`. Both URLs are HTTPS, both file names
are safe single-segment names, roles are unique, and each `license` is `Gemma Terms of Use`.

### Scenario 13: Opt-in real download verifies both hosted packs

Given `THOUGHTS_MODEL_REAL_DOWNLOAD=1` and enough free disk space
When `RealModelPackDownloadTest` runs with the production HTTP client, file store, and downloader
Then it downloads both `PinnedModelPacks.PRODUCTION` artifacts into a temporary directory, observes
monotonic `Downloading.bytesDownloaded` progress, asserts each final file has the exact pinned byte
size and SHA-256, asserts the persisted state is `INSTALLED`, and deletes the downloaded files.
Without that environment variable the test is skipped before any network or asset work, and the
default `:app:testDebugUnitTest --rerun` run performs no model download.

### Scenario 14: License notice is shipped before the download UI

Given the repository is prepared for the user-facing model setup
When the notice artifacts and the handoff are inspected
Then `model-packs/NOTICE.txt` contains the exact sentence
`Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms`,
`model-packs/GEMMA_TERMS.md` is present, and the spec states that `ai-readiness-states` must show
license acceptance plus a link/notice before the first download. No license UI is added here.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `ARCHITECTURE.md`, `DESIGN.md`,
  `docs/build-brief.md`, `docs/domain-model.md`, `docs/technical-discovery.md`,
  `docs/risks-and-open-questions.md`, `docs/specs/note-chunking-and-index-state.md`.
- `domain/model/ModelPack.kt`, `domain/repository/ModelPackRepository.kt`,
  `data/repository/ModelPackRepositoryImpl.kt`, `data/objectbox/entity/ModelPackEntity.kt`,
  `data/objectbox/mapper/ModelPackMapper.kt` — the persisted pack model already has every field the
  download engine needs, keyed uniquely by role.
- `data/di/DatabaseModule.kt`, `data/di/RepositoryModule.kt`, `ai/di/IndexingModule.kt`,
  `ai/di/ModelDownloadModule.kt`, `feature/notes/NotesEntryPoint.kt`, `Navigation.kt` — lazy Hilt
  graph, qualifier, and application-scope patterns; the download module exists and nothing injects
  the downloader at startup.
- `AndroidManifest.xml` — `android.permission.INTERNET` is declared once for the one-time download.
- `app/build.gradle.kts`, `gradle/libs.versions.toml` — no HTTP client dependency; WorkManager,
  serialization, and coroutines are present; MediaPipe 1.2.2 pulls datatransport transitively and the
  CCT backend is already excluded.
- `app/src/test/kotlin/.../data/ObjectBoxTestBase.kt`, `ModelPackRepositoryTest.kt`,
  `feature/notes/MainDispatcherRule.kt`, `FakeReindexScheduler.kt` — temporary-store JVM tests,
  deterministic fakes, and `runTest` conventions. `ModelPackRepositoryTest` still uses
  `ModelPackFormat.TASK` for an embedding fixture, so `TASK` must remain a valid enum value.
- `app/src/test/kotlin/.../ai/download/PinnedModelPacksTest.kt`,
  `ModelPackDownloaderTest.kt`, `FileModelPackFileStoreTest.kt`, `FakeModelPackRepository.kt` — the
  existing fail-closed manifest assertions and the fake repository/harness the opt-in test can reuse.
- `app/src/main/kotlin/.../domain/model/ModelPack.kt` — `ModelPackFormat` currently has `LITERTLM`
  and `TASK`; adding `TFLITE` needs no mapper or schema change because `ModelPackEntity.format` is a
  `String` and the mapper uses `valueOf`.
- `app/src/main/kotlin/.../ai/download/PinnedModelPacks.kt` — both entries are blank/zero and the
  KDoc still calls this a release blocker; the embedding entry uses `TASK` and `.task`.
- `model-packs/NOTICE.txt`, `model-packs/GEMMA_TERMS.md` — orchestrator-provided untracked files at
  planning time; `NOTICE.txt` already contains the required Gemma sentence verbatim plus source
  attribution.
- `app/objectbox-models/default.json` — the baseline that must not change.
- Settings/UI sources — the Models section is a static placeholder; no UI is added here.

### Existing Patterns To Follow

- Keep domain types pure; infrastructure lives under `data/` or `ai/`; `ui -> feature -> domain`.
- `ai/di/IndexingModule` shows the Hilt provider + qualifier pattern for AI infrastructure.
- Model-pack persistence is already a suspending repository with one row per role; reuse it without
  changes.
- JVM tests use `runTest`, `Dispatchers.Unconfined` for ObjectBox, temp directories for files, and
  fakes for platform seams; no emulator is needed.
- Gradle calls go through `bash scripts/gw.sh` with a 600 s timeout and redirected logs.
- Durable decisions belong in `ARCHITECTURE.md`, `docs/domain-model.md`,
  `docs/technical-discovery.md`, and `docs/risks-and-open-questions.md`.

### Current Gaps

- The download engine, fake tests, permission, and CCT exclusion are already implemented and
  independently accepted. The production constant is still blank, so the real download path returns
  `NotConfigured`.
- The embedding entry still uses `ModelPackFormat.TASK` and a `.task` file name, but the hosted
  EmbeddingGemma artifact is `.tflite`; `ModelPackFormat` has no `TFLITE` value yet.
- The notice and terms files exist in the worktree but are untracked and are not yet referenced by
  the spec/durable docs. No license-acceptance UI exists or is in scope; that handoff is missing from
  `ai-readiness-states`.
- Durable docs still describe the production pins as blank and the embedding file as `.task`.
- The default unit suite still has no real-download coverage. The new opt-in test is the only
  planned socket test and must stay out of the default run.
- The planner did not rerun Gradle; baseline evidence is from Session 029. The implementer must
  rerun `./init.sh` and the verification chain below.

## Design

### HTTP abstraction and production client

- `domain/download/ModelPackHttpClient.kt` defines:
  - `ModelPackHttpRequest(url: String, rangeStart: Long?)`
  - `ModelPackHttpResponse(statusCode: Int, totalBytes: Long?, rangeStart: Long?, contentLength: Long?, body: Flow<ByteArray>)`
  - `suspend fun execute(request): ModelPackHttpResponse`
- The body is a `Flow<ByteArray>` so cancellation is cooperative and JVM tests can use a flow/channel
  instead of MockWebServer.
- Production `ai/download/HttpUrlConnectionModelPackHttpClient.kt` uses `java.net.HttpURLConnection`:
  GET, `Accept-Encoding: identity`, `Range: bytes=<n>-` only when resuming, 15 s connect / 30 s read
  timeouts, redirects followed by the platform, 64 KiB body chunks, connection disconnected in
  `finally`. It rejects non-HTTPS URLs before connecting. No OkHttp/Ktor/MockWebServer dependency is
  added.
- `ai/download/ContentRange.kt` is pure: build `Range` headers and parse
  `bytes start-end/total` and `bytes */total`; unit-tested without network.

### File store, paths, and digest

- `ai/download/ModelPackFileStore.kt` + `FileModelPackFileStore.kt` own the models directory,
  required to be app-private: `context.getExternalFilesDir("models")`, falling back to
  `File(context.filesDir, "models")` when external app storage is unavailable.
- Paths are `models/<fileName>` (final) and `models/<fileName>.part` (partial). `fileName` must match
  `[A-Za-z0-9._-]+` and must not contain `/`, `\`, or `..`; invalid names fail manifest validation.
- The directory is created lazily on the first download/verify, never at app startup.
- Operations: size, usable space, append, truncate, delete, streaming `sha256` (64 KiB buffer,
  lowercase hex, `MessageDigest("SHA-256")`), and `install(partial, final)`.
- `install` fsyncs the partial, deletes an existing final only after verification, and renames the
  partial to final; if rename fails, copy to `final.tmp`, fsync, rename, delete the partial. The
  existing installed file is never touched before the new partial verifies.

### Download engine

`ai/download/ModelPackDownloader.kt` is an injectable `@Singleton` with:

- `manifest: List<PinnedModelPack>` (the injectable pinned manifest)
- `httpClient: ModelPackHttpClient`, `fileStore: ModelPackFileStore`,
  `repository: ModelPackRepository`, `clock: () -> Long`, `retryPolicy: RetryPolicy`
- `val status: StateFlow<ModelPackDownloadStatus>` and
  `val events: SharedFlow<ModelPackDownloadStatus>` (`extraBufferCapacity = 64`,
  `DROP_OLDEST`); every transition and progress update goes to both. The state flow is conflated by
  design; tests collect `events` to assert progress.
- An internal `Mutex` serializes sessions; a second call waits.

`download(role)` flow:

1. Resolve and validate the pinned entry. Missing/invalid -> `NotConfigured`; no network, no write.
2. If the persisted state is `INSTALLED` and the final file length equals the pinned size, return
   `AlreadyInstalled` with no network. If a final file exists but the row is not `INSTALLED`, run the
   verification path first: a match upgrades the row; a mismatch deletes the final and starts fresh.
3. Resolve the partial. Delete an oversized partial. Compute
   `remaining = max(0, sizeBytes - partialSize)`.
4. Preflight: if `remaining > 0` and `usableSpace < remaining + SAFETY_MARGIN_BYTES` (64 MiB), emit
   `BlockedInsufficientStorage` and return `Blocked` without network or file writes. A complete
   partial may verify with zero extra space.
5. Persist `DOWNLOADING` (with the pinned metadata) and emit `Downloading`. If `partialSize == size`,
   skip the network and go to step 7.
6. Attempt loop, total budget `RetryPolicy(maxAttempts = 3, initialBackoffMillis = 1_000,
   multiplier = 2, maxBackoffMillis = 8_000)`:
   - Send `Range: bytes=<partialSize>-` only when `partialSize > 0`.
   - `200` with a partial: truncate to zero and restart that attempt from byte 0.
   - `206`: require a valid `Content-Range` whose start equals `partialSize`; reject a total that
     differs from the pinned size.
   - `416`: if `partialSize == sizeBytes`, verify; otherwise delete the partial and retry from zero.
   - `408`, `429`, `5xx`, `IOException`, timeouts: retryable. Emit `Retrying(nextAttempt)`, delay the
     backoff, recompute `partialSize` from disk, and retry. Keep the partial.
   - Other `4xx`: fatal `Failed(Http(status))`, keep the partial.
   - Overshoot (`written > remaining`) or a server total different from the pinned size: delete the
     partial, persist `CORRUPT`, emit `Corrupt(SizeMismatch)`.
   - A clean EOF before `sizeBytes`: retryable (resume); when attempts are exhausted, persist `FAILED`
     and keep the partial.
   - Write 64 KiB chunks, update progress after each chunk.
7. Persist `VERIFYING`, emit `Verifying`, and stream-hash the partial. Verify exact length and
   lowercase SHA-256 against the pinned value.
   - Mismatch: delete the partial, persist `CORRUPT`, clear `installedAt`, emit
     `Corrupt(ChecksumMismatch)`; do not auto-retry (a new call starts from zero).
8. Atomically install, persist `INSTALLED` with `installedAt = clock()`, emit `Installed`, return
   `Installed(pack)`.
9. `CancellationException`: emit `Cancelled(partialSize)`, persist `ABSENT` unless a valid installed
   file still exists, keep the partial, and rethrow.
10. `verifyInstalled(role)` re-hashes the final file without network for developer sideloads and
    repair; match -> `INSTALLED`, mismatch -> delete the file and persist `CORRUPT`.

### Progress, resume, checksum, retry observability

- Progress: `Downloading.bytesDownloaded`, `totalBytes`, `resumedFromBytes`, and `attempt` are emitted
  after every chunk; tests assert a monotonic sequence and `resumedFromBytes = N` on resume.
- Resume: the partial file length is the source of truth; the `Range` header is asserted by the fake
  client; `Content-Range` start/total are validated before appending.
- Checksum mismatch: partial deleted, `CORRUPT` persisted, `Corrupt(ChecksumMismatch)` emitted; no
  final file. This is deliberate so corrupt bytes cannot poison a later resume.
- Retry: `Retrying(attempt, maxAttempts, reason)` emitted before each backoff; the fake client records
  requests so tests assert attempts and error classification. `RetryPolicy` is injectable with zero
  delays for tests.
- Cancellation: `Cancelled(partialBytes)` plus a preserved partial proves the next session can resume.

### Manifest policy and release guard

- `ai/download/PinnedModelPacks.kt` contains the single production constant
  `PinnedModelPacks.PRODUCTION: List<PinnedModelPack>` with one entry per role. Both entries must be
  fully configured with the exact values in Acceptance Scenario 12. Do not add a third entry or a
  second source of truth.
- The KDoc must say the pins are verified against the public `model-packs-v1` release in
  `Juan-P-L/Thoughts-model-packs`, that the release assets are immutable for those pins, and that any
  change must ship with a new release tag and a fresh size/SHA-256 re-verification. Remove all
  "release blocker"/blank-pin wording from `PinnedModelPacks.kt` and `PinnedModelPack.kt`; blank pins
  remain only a validation test shape.
- Validation stays fail-closed for synthetic entries: `sourceUrl` must be a non-blank `https://` URL,
  `sha256` must be a lowercase 64-hex digest, `sizeBytes > 0`, `version` non-blank, `fileName` safe,
  and a partially pinned entry is rejected. Production being configured must not weaken these checks.
- `PinnedModelPacksTest` must assert the exact production values, exact sizes, lowercase 64-hex
  SHA-256 values, the exact full HTTPS URLs (and the shared
  `https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/` prefix), safe
  file names, unique roles, and that the embedding entry is `TFLITE` with the real `.tflite` name.
  Replace the old `productionEntriesAreValidAndEitherBlankOrFullyConfigured` and
  `productionShipsNoInventedOrPartialPin` assertions with fully-configured production assertions;
  keep synthetic blank/partial/invalid-entry tests.
- No remote manifest is fetched; this is a compile-time pin, so there are no update checks. Changing
  a pin is a release action, not a runtime update.

### Format and persistence

- Add `TFLITE` to `domain/model/ModelPack.kt`'s `ModelPackFormat`. Keep `LITERTLM` and `TASK`
  because persisted rows and test fixtures may still contain `"TASK"`; removing it would make the
  mapper's `valueOf` fail on old rows.
- `ModelPackEntity.format` stays a `String` defaulting to `LITERTLM`; `ModelPackMapper` uses
  `valueOf`. No entity, column, index, query, or `app/objectbox-models/default.json` change is
  expected. Search for exhaustive `when` expressions over `ModelPackFormat` and update them; if none
  exist (the current sources have none), rely on compilation to prove it.
- Switch only the embedding production pin to `ModelPackFormat.TFLITE` and
  `embeddinggemma-300M_seq512_mixed-precision.tflite`. The LLM pin stays `LITERTLM` with
  `gemma3-1b-it-int4.litertlm`.

### License notice and acceptance handoff

- Commit the orchestrator-provided `model-packs/NOTICE.txt` and `model-packs/GEMMA_TERMS.md`.
  `NOTICE.txt` must contain the required sentence verbatim:
  `Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms`.
  The current file also carries source attribution; keep that attribution unless the orchestrator
  explicitly asks for a one-line file, and never paraphrase the required sentence.
- These files stay at the repository root; do not package models or notices in the APK and do not
  add an `assets/` model. The owner has accepted the Gemma Terms for this repository and the public
  release.
- `ai-readiness-states` must show license acceptance and a link/notice before the first download.
  This slice ships the artifacts and records the requirement only; no screen, string, ViewModel, or
  Settings entry is added.

### Opt-in real-download test

- Add `app/src/test/kotlin/com/thoughts/app/ai/download/RealModelPackDownloadTest.kt`.
- At the start (before creating any temp directory, file store, HTTP client, or network work), skip
  unless `System.getenv("THOUGHTS_MODEL_REAL_DOWNLOAD") == "1"`. Use JUnit 4
  `Assume.assumeTrue(...)` so the default run reports it as skipped, or an explicit early return
  before any asset work. Do not weaken this gate.
- Build a temporary directory with `Files.createTempDirectory(...)`; construct
  `HttpUrlConnectionModelPackHttpClient`, `FileModelPackFileStore(tempDir)`,
  `FakeModelPackRepository`, a fixed clock, and `ModelPackDownloader(PinnedModelPacks.PRODUCTION,
  httpClient, fileStore, repository, clock, RetryPolicy())`.
- Subscribe to `downloader.events` before starting (launch the collector undispatched or with an
  unconfined test dispatcher so no early event is lost), then download `LLM` and `EMBEDDING`
  sequentially. For each role assert:
  `Installed` is returned; `pack.state == INSTALLED`; the final file exists under the temp directory
  with exactly the pinned `sizeBytes`; streaming SHA-256 equals the pinned lowercase digest (reuse
  `fileStore.sha256OfFinal` or `MessageDigest`); and the `Downloading.bytesDownloaded` sequence is
  non-decreasing and ends at `sizeBytes`. A retry is acceptable in principle but should be reported;
  progress must not go backwards.
- Use a real-time coroutine scope (`runBlocking`) or an explicitly extended `runTest` timeout; the
  full download is roughly 764 MB across both files. The shell command has a 1800 s timeout.
- Delete both final files and the temp directory in a `finally` block even when an assertion fails.
  The test must leave no model file in the repo or app storage.
- This test is the only JVM test allowed to open a socket. `PinnedModelPacksTest` and the other
  download tests remain deterministic and offline.

### Permissions and datatransport decision

Already implemented by the original slice; this extension must not change it.

- `app/src/main/AndroidManifest.xml` declares `android.permission.INTERNET` once for the one-time
  download; there is no runtime permission, cleartext config, or broad storage permission.
- `app/build.gradle.kts` excludes the narrow
  `com.google.android.datatransport:transport-backend-cct` module while keeping `transport-runtime`
  available so MediaPipe can link. Do not exclude the whole group and do not re-add the CCT backend.
- Verification is a regression check: `:app:dependencyInsight --dependency transport-backend-cct`
  must report no match; the resolved runtime classpath must contain no `transport-backend-cct`; the
  merged manifest must contain no CCT backend component; `aapt2 dump permissions` must show
  `INTERNET`. This slice does not claim to prove zero MediaPipe events; it proves no upload backend
  exists. Any change to this area is out of scope.

### No UI

- No screen, Settings entry, ViewModel, navigation key, string resource, screenshot, or readiness
  state is added. The Settings "Models" section stays a placeholder.
- The engine is not injected at startup; nothing calls it until `ai-readiness-states` adds a caller.
  Notes therefore have no new startup path, network path, or failure path.
- `ai-readiness-states` will own the setup UI, progress presentation, retry action, license
  acceptance, and readiness state machine, and must consume this engine's `status`/`events` and
  `ModelPackRepository` rows. The later model loader must trust an `INSTALLED` row written by this
  engine or call `verifyInstalled(role)` before loading; it must never load a mismatched file.

### Durable doc corrections (exact targets)

- `ARCHITECTURE.md` "Model Pack Download": replace the blank/zero production-manifest wording with the
  configured `model-packs-v1` pins, the `TFLITE` embedding format, and the notice/license handoff.
  "Verification Surfaces": change "No test opens a socket..." to state the default suite opens no
  socket and the opt-in `RealModelPackDownloadTest` is the sole exception.
- `docs/technical-discovery.md`: change the embedding runtime row and candidate table from `.task` to
  `.tflite` (exact `179132472` bytes); update "Model Pack Download" pins to configured; update
  "Integrations" hosting to the decided public release/tag; update "Testing and Verification" for the
  opt-in test; remove the hosting blocker from "Open Technical Decisions".
- `docs/domain-model.md`: add `TFLITE` to the `format` list; change the pinned-manifest rule to
  "production pins are verified/configured" while synthetic blank/partial entries still fail closed;
  update the edge-case wording that says a production entry is blank.
- `docs/risks-and-open-questions.md`: remove the model-hosting/blank-pin blocker from "Blocking Next
  Phase" (keep the separate ObjectBox Beta License review as its own item); add a resolved
  hosting/Gemma-terms/NOTICE entry and update the existing "Model-pack download" Resolved bullet;
  add the third-party redistribution/license risk; update Research Tasks 7 and 14 to reflect the
  hosted pins and accepted terms.

## Data And Models

- Add `domain/model/PinnedModelPack.kt` with the pinned spec and
  `toModelPack(state, installedAt): ModelPack`.
- Add `domain/model/ModelPackDownloadStatus.kt` (status + failure sealed types) with no Android
  imports.
- Add `ModelPackFormat.TFLITE`; keep `LITERTLM` and `TASK`. Reuse `ModelPack`, `ModelPackRole`,
  `ModelPackRuntime`, and `ModelPackState` unchanged. Only `ModelPack` rows are written, through the
  existing `ModelPackRepository.upsert`.
- `ModelPackRepository` and `ModelPackRepositoryImpl` are unchanged. No new entity, column, index,
  query, or Flow is required. The enum is stored by name in the existing string column, so
  `app/objectbox-models/default.json` must remain byte-identical.
- The `.part` and final files are outside the database; the filesystem is the resume source of truth,
  so no progress column is added.

## Files

Create (original slice; most already exist):

- `app/src/main/kotlin/com/thoughts/app/domain/model/PinnedModelPack.kt`
- `app/src/main/kotlin/com/thoughts/app/domain/model/ModelPackDownloadStatus.kt`
- `app/src/main/kotlin/com/thoughts/app/domain/download/ModelPackHttpClient.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/PinnedModelPacks.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/ContentRange.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/ModelPackFileStore.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/FileModelPackFileStore.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/HttpUrlConnectionModelPackHttpClient.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/download/ModelPackDownloader.kt`
- `app/src/main/kotlin/com/thoughts/app/ai/di/ModelDownloadModule.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/FakeModelPackHttpClient.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/FakeModelPackRepository.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/ModelPackDownloaderTest.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/DownloadProtocolTest.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/FileModelPackFileStoreTest.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/PinnedModelPacksTest.kt`
- `app/src/test/kotlin/com/thoughts/app/ai/download/RealModelPackDownloadTest.kt` (extension)
- `app/src/test/kotlin/com/thoughts/app/data/ModelPackDownloadPersistenceTest.kt`

Modify (extension):

- `app/src/main/kotlin/com/thoughts/app/domain/model/ModelPack.kt` — add `ModelPackFormat.TFLITE`;
  keep `LITERTLM` and `TASK`.
- `app/src/main/kotlin/com/thoughts/app/domain/model/PinnedModelPack.kt` — refresh the KDoc so blank
  pins are described as a synthetic/fail-closed shape, not the release state.
- `app/src/main/kotlin/com/thoughts/app/ai/download/PinnedModelPacks.kt` — fill both entries with the
  exact `model-packs-v1` pins; switch the embedding entry to `TFLITE`/`.tflite`; replace the
  release-blocker KDoc with the verified-release/immutable-tag wording.
- `app/src/test/kotlin/com/thoughts/app/ai/download/PinnedModelPacksTest.kt` — replace the
  blank-production assertions with exact fully-configured assertions; keep synthetic fail-closed
  cases.
- `ARCHITECTURE.md` — configured production manifest and release tag, `TFLITE`, notice/license
  handoff, default-vs-opt-in test boundary.
- `docs/domain-model.md` — `TFLITE` in the format list, configured production pins, license
  acceptance handoff, updated blank-pin edge case.
- `docs/technical-discovery.md` — real embedding `.tflite` artifact/size, configured pins, hosting
  decision, opt-in real test, default-suite no-network rule.
- `docs/risks-and-open-questions.md` — hosting decided, Gemma Terms accepted, NOTICE/terms shipped,
  third-party redistribution/license note, updated download research tasks.
- `docs/specs/model-pack-download.md` — this extension.
- `feature_list.json`, `PROGRESS.md`, `docs/validations/model-pack-download.md` — implementation
  evidence now; validator acceptance later (`feature_list.json` status `passing` by the implementer,
  `accepted` only by the orchestrator/validator after an `accept`).

Add (orchestrator-provided files):

- `model-packs/NOTICE.txt` — required Gemma notice verbatim plus attribution.
- `model-packs/GEMMA_TERMS.md` — copy of the Gemma Terms of Use.

Do not modify `app/objectbox-models/default.json`, note sources, screens, navigation, strings,
`gradle/libs.versions.toml`, dependencies, `AndroidManifest.xml`, `app/build.gradle.kts`, permissions,
or datatransport exclusions.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — configured `PinnedModelPacks.PRODUCTION` and `model-packs-v1` release
  tag, `TFLITE`, notice/license handoff, and the default-suite-no-network vs opt-in-real-test
  boundary. Keep the existing download engine, file layout, state mapping, permission/datatransport,
  and lazy-startup documentation.
- `docs/domain-model.md`: update — add `TFLITE`, state that production pins are verified/configured,
  keep synthetic fail-closed validation, and record the license-acceptance handoff.
- `docs/technical-discovery.md`: update — real `.tflite` embedding artifact and exact sizes, hosting
  decision and release tag, configured pins, opt-in real-download test, and the default-suite
  no-network rule.
- `docs/risks-and-open-questions.md`: update — hosting is decided and resolved; Gemma Terms accepted
  by the owner; NOTICE/terms shipped; add third-party model redistribution/license risk and update
  the download research tasks. Remove the blank-pin release blocker.
- `CONTEXT.md`: not needed — `Model Pack` and `Model Pack State` already define the vocabulary.
- `AGENTS.md`: not needed — workflow, startup path, and verification commands do not change.
- `CONSTRAINTS.md`: not needed — the file does not exist; durable rules are recorded in
  `ARCHITECTURE.md`.
- `DESIGN.md`: not needed — no UI in this slice; the Model Setup/license components belong to
  `ai-readiness-states`.
- `docs/build-brief.md`: not needed — product behavior is already documented.
- `docs/validations/model-pack-download.md`: update after revalidation — add this extension's
  acceptance record; do not rewrite the original validation history.

## Implementation Plan

1. Add the pinned/status domain types and fail-closed manifest validation with tests.
2. Add the HTTP port, Content-Range helpers, production `HttpURLConnection` client, and protocol tests.
3. Add the file store with safe paths, preflight space, append/truncate, streaming SHA-256, and atomic
   install; test with temporary directories.
4. Implement `ModelPackDownloader` with progress/events, resume, retry/backoff, corrupt/failed/
   cancelled/blocked outcomes, and repository state writes; test with fake HTTP and a fake repository.
5. Wire Hilt lazily; add the real-ObjectBox persistence test; do not add an entry point or UI.
6. Reintroduce `INTERNET`, exclude the CCT backend, and capture dependency/manifest evidence.
7. Run the verification chain, update durable docs, and record evidence.
8. Add `ModelPackFormat.TFLITE`, keep `LITERTLM`/`TASK`, and prove the mapper/schema path compiles
   without a `default.json` change.
9. Fill `PinnedModelPacks.PRODUCTION` with the exact `model-packs-v1` values and switch the embedding
   entry to `TFLITE`/`.tflite`; replace the release-blocker KDoc.
10. Rewrite `PinnedModelPacksTest` for fully configured exact production pins while keeping synthetic
    fail-closed validation tests.
11. Ship `model-packs/NOTICE.txt` and `model-packs/GEMMA_TERMS.md`; document the license-acceptance
    handoff for `ai-readiness-states`.
12. Add the env-gated `RealModelPackDownloadTest`; prove the default unit suite still performs no
    download and run the opt-in test with a 1800 s shell timeout.
13. Re-verify the hosted files, update the durable docs/validation record, and leave evidence for the
    validator.

## Implementation Tasks

- [x] Add `PinnedModelPack`, download status/failure types, and `toModelPack`.
- [x] Add `PinnedModelPacks.PRODUCTION` with one entry per role, blank pins, and validation.
- [x] Add `ModelPackHttpClient`, `ContentRange` parsing/building, and the `HttpUrlConnection` client.
- [x] Add `ModelPackFileStore`/`FileModelPackFileStore` with safe paths, preflight, streaming hash,
      and atomic install.
- [x] Implement `ModelPackDownloader` with progress/events, Range resume, retry policy, storage
      preflight, checksum handling, cancellation, and state persistence.
- [x] Add `ModelDownloadModule` Hilt providers; keep the graph lazy and add no UI/entry point.
- [x] Replace the manifest `INTERNET` strip and exclude `transport-backend-cct`.
- [x] Add all unit, protocol, file-store, manifest, and ObjectBox persistence tests.
- [x] Run the verification chain and capture evidence; confirm `default.json` is unchanged.
- [x] Update the five durable docs and set the feature to `passing` (not `accepted`).

Extension tasks (this session; keep the checked history above):

- [x] Add `ModelPackFormat.TFLITE`; keep `LITERTLM` and `TASK`; update any exhaustive `when`.
- [x] Fill both `PinnedModelPacks.PRODUCTION` entries with the exact sizes, lowercase SHA-256 values,
      and `model-packs-v1` HTTPS URLs; switch embedding to `TFLITE`/`.tflite`; replace the
      release-blocker KDoc.
- [x] Rewrite `PinnedModelPacksTest`: exact production pins, URL prefix, safe names, unique roles,
      embedding `TFLITE`, and retained synthetic fail-closed cases.
- [x] Ship `model-packs/NOTICE.txt` and `model-packs/GEMMA_TERMS.md`; verify the required notice
      sentence verbatim.
- [x] Add `RealModelPackDownloadTest` with the `THOUGHTS_MODEL_REAL_DOWNLOAD=1` gate and cleanup.
- [x] Re-download/re-hash the hosted files (or run the opt-in test) before committing.
- [x] Update `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, and
      `docs/risks-and-open-questions.md`.
- [x] Run the verification chain, capture evidence, and set `feature_list.json` to `passing`; leave
      `accepted` to the validator/orchestrator.

## Test Plan

Default JVM suite: no emulator, no real network, no model file. The only exception is the
environment-gated real-download test, which is skipped by default.

- `ModelPackDownloaderTest`
  - progress: multiple increasing `Downloading` events, then `Verifying`, `Installed`; file bytes
    equal the served content.
  - resume: pre-seeded partial, request `Range: bytes=N-`, 206 append, `resumedFromBytes = N`.
  - server ignores Range: 200 full body truncates and rewrites exactly once.
  - checksum mismatch: final absent, partial deleted, `CORRUPT` persisted, `Corrupt` emitted.
  - size overshoot and server/manifest total disagreement: `CORRUPT`, partial deleted.
  - retry: two transient failures then success; three requests; `Retrying` events; final installed.
  - retry exhaustion: `FAILED`, partial kept, no final file.
  - truncated body: retries and resumes; exhaustion keeps the partial and persists `FAILED`.
  - storage preflight: low usable space -> `Blocked`, zero HTTP requests, zero bytes written;
    a complete partial can verify with zero extra space.
  - cancellation: cancel mid-stream -> `Cancelled`, partial preserved, `ABSENT`, next call resumes.
  - unconfigured/invalid manifest: `NotConfigured`, zero requests, no state write.
  - already installed: `AlreadyInstalled`, zero requests; an unverified leftover final is hashed,
    adopted on match, and deleted on mismatch; a missing/size-mismatched final is downgraded.
  - `verifyInstalled`: valid file -> `INSTALLED`; bad hash -> file deleted and `CORRUPT`.
- `DownloadProtocolTest`: Range header builder, `Content-Range` parser (normal, `*/total`, malformed),
  retryable/fatal status classification.
- `FileModelPackFileStoreTest`: temp-directory append/truncate/size, streaming SHA-256 known vector,
  atomic install replaces the old final only after success, traversal-unsafe names rejected.
- `PinnedModelPacksTest`: both production entries are fully configured (not blank/partial), with the
  exact sizes, lowercase 64-hex SHA-256 values, and HTTPS URLs under
  `https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/`; safe file
  names, unique roles, LLM `LITERTLM`/`.litertlm`, embedding `TFLITE`/`.tflite`, license
  `Gemma Terms of Use`. Keep synthetic tests that prove blank/partial/non-HTTPS/bad-hash/zero-size/
  unsafe-name/blank-version entries still fail closed. Do not assert that production is blank.
- `RealModelPackDownloadTest` (opt-in, `THOUGHTS_MODEL_REAL_DOWNLOAD=1` only): production HTTP
  client, file store, fake repository, and downloader; sequential LLM + embedding downloads into a
  temp directory; monotonic progress, exact byte size, exact SHA-256, `INSTALLED`, cleanup. Without
  the env var it is skipped before any network/asset work.
- `ModelPackDownloadPersistenceTest` (extends `ObjectBoxTestBase`): a real `ModelPackRepositoryImpl`
  row goes `DOWNLOADING -> VERIFYING -> INSTALLED`, `installedAt` is set, and a corrupt run writes
  `CORRUPT`; the schema/model file is untouched. No production-format migration is claimed.
- Existing `ModelPackRepositoryTest` and all other suites remain green; `TASK` fixtures may remain.

## Verification

Run from the repo root with Git Bash, redirect Gradle output to a log, and use a 600 s timeout except
for the opt-in real-download run:

- `./init.sh` — startup gate; expect `Baseline verification passed.` and `BUILD SUCCESSFUL`.
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` in a shell without
  `THOUGHTS_MODEL_REAL_DOWNLOAD` — default suite; must be green, must include the updated
  `PinnedModelPacksTest`, and must report `RealModelPackDownloadTest` skipped/ignored with no model
  download. This is the required default proof.
- Opt-in real test, 1800 s timeout and its own log:
  `THOUGHTS_MODEL_REAL_DOWNLOAD=1 bash scripts/gw.sh :app:testDebugUnitTest --rerun --tests com.thoughts.app.ai.download.RealModelPackDownloadTest`
  — expect both packs downloaded, exact sizes/SHA-256, `INSTALLED`, cleanup, and no leftover model
  file. This command also re-confirms the hosted bytes before the commit.
- `bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath`
  — expect `No dependencies matching given input were found`.
- `bash scripts/gw.sh :app:dependencies --configuration debugRuntimeClasspath > build/deps.txt` then
  `rg "transport-backend-cct|datatransport" build/deps.txt` — `transport-runtime` may remain;
  `transport-backend-cct` must not.
- `bash scripts/gw.sh :app:assembleDebug` when packaging evidence is needed, then inspect the merged
  manifest and APK permissions (`find app/build/intermediates -path '*manifest*' -name AndroidManifest.xml`
  and/or `"$ANDROID_HOME"/build-tools/<version>/aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk`);
  expect exactly one `android.permission.INTERNET`, no broad storage permission, and no CCT backend
  component. The extension changes no manifest/build file, so this is a regression check, not a new
  permission surface.
- `git diff --exit-code -- app/objectbox-models/default.json` — schema baseline unchanged despite the
  new enum value.
- `git diff --check` — whitespace clean.
- No `:app:connectedDebugAndroidTest` or screenshot suite is required because this slice adds no UI,
  navigation, or screenshot reference. If the implementer adds any UI (out of scope), the connected
  and screenshot suites become mandatory.
- Do not push and do not create a new branch/PR. One local Conventional Commit for the extension.

## Evidence To Capture

- Baseline output/exit code and unit suite totals with the updated and new suite names.
- `PinnedModelPacksTest` output proving both production entries are fully configured with the exact
  sizes, lowercase SHA-256 values, release URL prefix, safe names, unique roles, and embedding
  `TFLITE`.
- Default `:app:testDebugUnitTest --rerun` output proving `RealModelPackDownloadTest` is skipped and
  no model download occurred.
- Opt-in test log proving both hosted artifacts downloaded, monotonic progress, exact size, exact
  SHA-256, `INSTALLED`, and cleanup. Include the command, env var, timeout, and final test count.
- The previously captured engine evidence remains valid because this extension does not change the
  engine behavior: progress, `Range`, 206/200/416, retry, preflight, corrupt, cancellation, and
  `NotConfigured` synthetic guards.
- Dependency-insight/dependency-tree output proving `transport-backend-cct` absence.
- Merged-manifest/APK permission output showing `INTERNET` once and no new dangerous permission.
- `git diff --exit-code -- app/objectbox-models/default.json` exit 0 and `git diff --check` clean; no
  note/UI/navigation/screenshot/dependency/permission changes.
- The exact notice sentence and both `model-packs/` files are present; durable docs no longer call
  the production pins blank or the embedding artifact `.task`.

## Risks And Open Questions

- The pins are only as trustworthy as the hosted release. If an asset is re-uploaded under the same
  `model-packs-v1` tag, every future download fails as `CORRUPT` after a full transfer. Mitigation:
  treat the release tag as immutable; a changed artifact requires a new tag plus updated pins and
  re-verification. The opt-in test is the re-confirmation check before commit.
- The public release redistributes unmodified Gemma 3 1B and EmbeddingGemma artifacts. The owner has
  accepted the Gemma Terms for this project, and `NOTICE.txt`/`GEMMA_TERMS.md` are shipped, but any
  change of repository visibility, distribution channel, or commercial use requires a fresh license
  review. The model files are not bundled in the APK.
- `NOTICE.txt` currently carries the required notice plus source attribution. If the orchestrator
  requires a one-line file, the required sentence must remain byte-exact; do not paraphrase it.
- The license-acceptance screen/link is not implemented here. `ai-readiness-states` must gate the
  first download behind an explicit acceptance and a link/notice, or the user-facing flow is
  incomplete from a compliance standpoint.
- The opt-in test downloads about 764 MB and needs roughly 1 GB free (the engine adds a 64 MiB
  preflight margin per remaining file). It is unsuitable for CI and must never run in the default
  suite; a developer without bandwidth/disk must leave it skipped.
- The real test uses `runBlocking` or an extended real-time `runTest`; virtual-time test helpers and
  short default timeouts must not be used, or the download will be cut off.
- No WorkManager/foreground service: a caller must keep the coroutine alive. Process death is handled
  by the `.part` file and Range resume on the next call, but background progress while the app is
  gone is a later slice.
- No ETag/If-Range: a resumed partial from a changed server object is caught by the final SHA-256 and
  deleted as `CORRUPT`. This is safe but can force a full re-download.
- Excluding `transport-backend-cct` may expose a MediaPipe runtime link issue in `embedding-pipeline`;
  revalidate initialization there. Do not re-add the backend to make MediaPipe run.
- `File.getUsableSpace()` is advisory and can race with other writers; the engine still handles
  write/verify failures. External app storage may be unavailable; the fallback is internal storage,
  which may have less free space.
- Checksum mismatch does not auto-retry; a user-triggered retry starts from zero because the bad
  partial is deleted.
- A developer-sideloaded `embeddinggemma-300m.task` is not migrated or deleted by this extension.
  The new pin downloads the `.tflite` file separately; the old file is orphaned until manually
  removed. Do not treat an old `.task` row/file as the current embedding pack.
- No UI means the user cannot start the download in this slice; `ai-readiness-states` owns the
  trigger, progress presentation, retry, license acceptance, and readiness state machine.
- Open question: should `TASK` remain in `ModelPackFormat` indefinitely for old persisted rows? This
  spec keeps it to avoid `valueOf` failures on historical rows and because a test fixture still uses
  it; removing it would need a migration or tolerant mapper and is out of scope.

## Validator Checklist

- [ ] The complete engine still exists and its behavior is unchanged: HTTPS request, progress, Range
      resume, partial file, retry/backoff, storage preflight, streaming SHA-256, atomic
      verify-before-install, and cancellation.
- [ ] Deterministic fake-HTTP tests cover progress, resume, checksum mismatch, retry, preflight,
      synthetic unconfigured entries, and cancellation; the default run performs no real download.
- [ ] `PinnedModelPacks.PRODUCTION` is the single documented constant, both entries are fully
      configured with the exact `model-packs-v1` sizes/SHA-256/URLs, the embedding entry is `TFLITE`
      with the real `.tflite` name, and the KDoc records the immutable-release/tag rule.
- [ ] `PinnedModelPacksTest` has no blank-production assertion and keeps synthetic fail-closed
      validation coverage.
- [ ] `model-packs/NOTICE.txt` contains the required Gemma sentence verbatim, `GEMMA_TERMS.md` is
      present, and the license-acceptance handoff for `ai-readiness-states` is documented.
- [ ] `RealModelPackDownloadTest` is skipped unless `THOUGHTS_MODEL_REAL_DOWNLOAD=1`; the opt-in run
      proves exact size/SHA-256/`INSTALLED` for both hosted packs and cleans up.
- [ ] `ModelPackRepository`/entity are unchanged; only `upsert` is used; `default.json` is unchanged
      and `TASK` remains readable.
- [ ] `android.permission.INTERNET` is present exactly once and only for the download;
      `transport-backend-cct` is absent with command evidence; no broad storage permission is added.
- [ ] No UI, readiness state, Settings entry, strings, navigation, LLM/MediaPipe load, inference,
      prompt, transform, dependency, or model update check was added; no new runtime network path
      exists outside the download.
- [ ] Notes remain unaffected: no startup injection, no background worker, and failures confined to
      the download status/ModelPack row.
- [ ] Durable docs and `feature_list.json`/`PROGRESS.md` evidence are updated; status is `passing`,
      not `accepted`; one local Conventional Commit, no push/branch/PR.

## Implementation Notes

### Historical implementation (original slice, 2026-11-09)

Implemented on branch `feature/model-pack-download` from base `f27870d` with an uncommitted working
tree (implementer session; no commit, no push, no acceptance). This section is the original accepted
slice; where it says the production pins are blank or the embedding file is `.task`, the extension
below supersedes it.

- Deliverables: `domain/download/ModelPackHttpClient`, `domain/model/PinnedModelPack` +
  `ModelPackDownloadStatus`/`ModelPackDownloadFailure`, `ai/download/{PinnedModelPacks,ContentRange,
  ModelPackFileStore,FileModelPackFileStore,HttpUrlConnectionModelPackHttpClient,ModelPackDownloader}`,
  and the lazy `ai/di/ModelDownloadModule`. `ModelPackDownloader` exposes a conflated `status`
  `StateFlow` and a 64-slot `events` `SharedFlow`; an internal `Mutex` serializes sessions.
- Verification (working tree at this session):
  - `./init.sh` -> `BUILD SUCCESSFUL`, `Baseline verification passed.` (startup baseline).
  - `bash scripts/gw.sh :app:testDebugUnitTest --rerun` -> `BUILD SUCCESSFUL`; 26 suites / 184
    tests / 0 failures / 0 errors / 0 skipped. New suites: `ModelPackDownloaderTest` 18,
    `DownloadProtocolTest` 5, `FileModelPackFileStoreTest` 6, `PinnedModelPacksTest` 7,
    `ModelPackDownloadPersistenceTest` 2 (real temporary ObjectBox store). Previous baseline was 21
    suites / 146 tests.
  - `bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct
    --configuration debugRuntimeClasspath` -> `No dependencies matching given input were found`.
  - `bash scripts/gw.sh :app:dependencies --configuration debugRuntimeClasspath` contains
    `transport-api`/`transport-runtime` and `firebase-encoders` but no `transport-backend-cct`.
  - `bash scripts/gw.sh :app:assembleDebug` -> `BUILD SUCCESSFUL`; `aapt2 dump permissions
    app-debug.apk` shows `android.permission.INTERNET` exactly once plus the pre-existing WorkManager
    permissions, with no broad storage permission. The merged manifest has one INTERNET node and only
    `transport-runtime` scheduling components (`JobInfoSchedulerService`,
    `AlarmManagerSchedulerBroadcastReceiver`, `TransportBackendDiscovery`); no CCT component.
  - `git diff --exit-code -- app/objectbox-models/default.json` -> exit 0; the worktree SHA-256
    (`f753f4...3390f1`) equals `git show HEAD` byte-for-byte. `git diff --check` -> clean.
  - No connected or screenshot suite was run because this slice adds no UI, navigation, or
    screenshot reference.
- Deviations: none in behavior. The `FileModelPackFileStore` constructor takes a `File` (production
  resolves it through `forContext(context)`), which gives the JVM tests a temp-directory seam without
  Robolectric. Tests use a small delegating `SpaceLimitedFileStore` inside the test file to force the
  preflight path. No OkHttp/Ktor/MockWebServer or other dependency was added.
- The original production manifest was intentionally blank: both `PinnedModelPacks.PRODUCTION`
  entries had `sourceUrl = ""`, `sha256 = ""`, `sizeBytes = 0`, and `download` returned
  `NotConfigured` with zero requests. This is superseded by the extension: the current constant must
  be fully pinned and the old blank-production assertions must be removed.
- The CCT exclusion is the narrow `transport-backend-cct` module exclusion; the whole group was not
  excluded and `transport-runtime` remains available.

### Extension implementation notes (implementer, working tree at `b760908` + uncommitted changes)

No branch, issue, PR, commit, or push was created. Scope stayed inside the extension: engine,
repository, entity, UI, navigation, strings, dependencies, `INTERNET`, and the datatransport
exclusion are unchanged.

- Format/manifest change: `ModelPackFormat` is now `LITERTLM`, `TFLITE`, `TASK`. `TASK` stays for
  historical rows (`ModelPackMapper.valueOf`) and test fixtures. `ModelPackEntity.format` remains a
  `String` defaulting to `LITERTLM`, so `app/objectbox-models/default.json` is byte-identical. Both
  `PinnedModelPacks.PRODUCTION` entries are fully pinned exactly as in Acceptance Scenario 12; the
  embedding entry uses `TFLITE` and `embeddinggemma-300M_seq512_mixed-precision.tflite`. The
  release-blocker KDoc was replaced with the immutable `model-packs-v1`/new-tag rule; the
  `PinnedModelPack`/`hasBlankPin`/`validationError` KDoc now describes blank pins as a synthetic
  fail-closed shape. No exhaustive `when` over `ModelPackFormat` exists; compilation proves it.
- `PinnedModelPacksTest` result: 8 tests pass. `productionHasExactlyOneEntryPerRole`,
  `productionEntriesAreFullyConfigured` (not blank, `isConfigured`, HTTPS prefix, safe names,
  lowercase 64-hex digest, positive size, `Gemma Terms of Use`),
  `productionMatchesTheVerifiedModelPacksV1Release` (exact runtime/format/version/fileName/size/SHA-256/URL
  for both roles), and `productionEmbeddingUsesTheRealTfliteArtifactAndLlmKeepsLitertlm` replace the
  old blank-production assertions. Synthetic coverage remains: blank valid-but-not-configured,
  fully configured synthetic valid, six partial combinations rejected, and invalid HTTP/file URL,
  uppercase/short/long SHA-256, zero/negative size, blank version, and traversal/unsafe names
  rejected. No test asserts that production is blank.
- Notice artifacts: `model-packs/NOTICE.txt` (627 bytes) contains verbatim
  `Gemma is provided under and subject to the Gemma Terms of Use found at gemma.ai/resources/terms`
  plus source attribution and the trademark line; `model-packs/GEMMA_TERMS.md` is present (10,373
  bytes). Both are repository-root files only; nothing is packaged in the APK. `ai-readiness-states`
  must still show acceptance plus the notice/link before the first download.
- Hosted-file re-confirmation: the cached copies
  (`C:\Users\JP\AppData\Local\Temp\opencode\thoughts-models\`) re-hashed to
  `1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be` (584,417,280 bytes) and
  `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a` (179,132,472 bytes), matching
  the pins. The opt-in run below re-downloaded both hosted URLs and matched again.
- Default suite: `./init.sh` -> `BUILD SUCCESSFUL in 39s`, `Baseline verification passed.`.
  `bash scripts/gw.sh :app:testDebugUnitTest --rerun` -> `BUILD SUCCESSFUL in 27s`; 29 suites / 199
  tests / 0 failures / 0 errors / 1 skipped. The single skip is   `RealModelPackDownloadTest` with
  `AssumptionViolatedException: Set THOUGHTS_MODEL_REAL_DOWNLOAD=1 ...`; no temp directory or model
  download was created (0.004 s). A final rerun after the documentation edits was also green
  (`BUILD SUCCESSFUL in 14s`) with the same 29 suites / 199 tests / 0 failures / 0 errors / 1 skipped,
  `PinnedModelPacksTest` 8 tests, and the opt-in test skipped in 0.003 s.
- Opt-in suite: `THOUGHTS_MODEL_REAL_DOWNLOAD=1 bash scripts/gw.sh :app:testDebugUnitTest --rerun
  --tests com.thoughts.app.ai.download.RealModelPackDownloadTest` (1800 s shell timeout, log
  `build/real-download.log`) -> `BUILD SUCCESSFUL in 47s`, 1 test / 0 skipped / 0 failures (test time
  34.1 s). Emitted evidence:
  `REAL_DOWNLOAD role=LLM bytes=584417280 sha256=1325ae36...bba98be progressEvents=36125 first=0
  last=584417280 attempts=[1] state=INSTALLED` and
  `REAL_DOWNLOAD role=EMBEDDING bytes=179132472 sha256=ad09e815...32e121a progressEvents=11080
  first=0 last=179132472 attempts=[1] state=INSTALLED`. Progress was non-decreasing for both roles,
  reached the pinned size, and each final SHA-256 matched the pin. The test deletes both files and
  the temp directory in `finally`; no `thoughts-real-model-download*` directory remains. One real
  attempt per file; no transient retry was needed. (Progress events exceed size/64 KiB because
  `InputStream.read` may return less than the 64 KiB buffer per chunk; progress is emitted per read.)
- Regression evidence: `:app:dependencyInsight --dependency transport-backend-cct --configuration
  debugRuntimeClasspath` -> `No dependencies matching given input were found`; `git diff --exit-code
  -- app/objectbox-models/default.json` -> exit 0; `git diff --check` -> exit 0 (only Git's
  LF-to-CRLF notices). No manifest, build, permission, dependency, note, UI, navigation, string, or
  screenshot source changed.
- Durable docs updated: `ARCHITECTURE.md` (configured pins, `TFLITE`, notice handoff, default-suite
  no-socket vs opt-in socket test), `docs/domain-model.md` (`TFLITE`, configured production pins,
  synthetic fail-closed rule, acceptance handoff), `docs/technical-discovery.md` (real `.tflite`
  artifact/size, configured pins, hosting decision, opt-in test, default-suite no-network rule) and
  `docs/risks-and-open-questions.md` (hosting/terms/NOTICE resolved, blank-pin blocker removed,
  ObjectBox license kept as its own blocker, third-party redistribution risk, research tasks 7/14).
  `feature_list.json` is `passing` with the evidence above; `accepted` is left to the
  validator/orchestrator.
- Deviations: none in behavior. The only notable observation is the read-size progress granularity
  above; the engine, API, and persisted schema are untouched.
