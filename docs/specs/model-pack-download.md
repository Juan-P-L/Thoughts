# Feature Implementation Spec: Download and verify model packs

## Source Feature

- `id`: `model-pack-download`
- `area`: `ai-setup`
- `depends_on`: `app-navigation-shell` (satisfied: `accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

- Planner loaded: `feature-spec`, `testing-setup`, `android-permissions-security`.
- Implementer and validator must load: `feature-spec`, `testing-setup`, `android-permissions-security`.
- No download/HTTP skill exists under `.agents/skills/`; do not load `litert-lm`, MediaPipe, or other AI
  runtime skills because no model is loaded or run in this slice.

## Intent

Implement the complete, resumable model-pack download engine and its verification gate, with a
compile-time pinned manifest that is injectable for tests. The engine must download over HTTPS to
app-private storage, resume with HTTP Range, report progress, enforce a storage preflight, retry
transient failures with backoff, verify the exact size and SHA-256 by streaming the file, and install
the verified file atomically. Notes must stay fully usable whether the download is skipped,
cancelled, blocked, or fails.

This is the engine required by `ai-readiness-states`; it does not add the setup screen, the readiness
state machine, model loading, or inference.

## Scope

- A `PinnedModelPack` manifest entry per role (`LLM`, `EMBEDDING`) with URL, SHA-256, and size.
- One documented production constant, `PinnedModelPacks.PRODUCTION`, which fails closed until its
  URL/SHA-256/size values are replaced with verified release values.
- An injectable HTTP port, tested with deterministic fake HTTP clients on the JVM; no MockWebServer
  and no new dependency.
- Resumable ranged download to `<external-app-files>/models/<fileName>` with a `<fileName>.part`
  partial file.
- Storage preflight against the app-private models directory's usable space.
- Streaming SHA-256 verification and atomic verification-before-install.
- Observable status/events: progress, resume, retry, verifying, installed, corrupt, failed,
  cancelled, blocked, not configured.
- Reintroduce `android.permission.INTERNET` for the one-time download only.
- Exclude the network-capable `transport-backend-cct` artifact from the MediaPipe telemetry chain.
- No new UI, no EN/ES strings, no settings entry (owned by `ai-readiness-states`).

## Non-Goals

- Loading LiteRT-LM or MediaPipe, model warm-up, inference, prompts, or transforms.
- The AI Readiness state machine, setup UI, progress UI, retry button, or Settings "Models" entry.
- A remote manifest fetch, model update checks, version negotiation, or custom model import UI.
- WorkManager, a foreground service, notifications, or background execution; the engine is a
  cancellable suspend API with resumable on-disk state. The caller owns the lifecycle.
- Changing `ModelPack`, `ModelPackEntity`, `ModelPackRepository`, or `app/objectbox-models/default.json`.
- Changing notes, indexing, retrieval, backups, navigation, or screenshots.
- Proving that every MediaPipe/datatransport event is never emitted. This slice proves the only
  network-capable transport backend is absent from the runtime classpath and merged manifest.

## Job Story

When I choose to enable on-device AI, I want the app to download the pinned model file safely and
resumably, so that a slow connection, a killed process, or a bad transfer cannot corrupt the model,
waste the whole download, or affect my notes.

## Users And Permissions

- The local device user: grants no runtime permission; `INTERNET` is an install-time normal
  permission used only by the download engine.
- No account, backend, analytics, or cloud AI is introduced.
- Notes features remain available even when the engine is never called, blocked, cancelled, or fails.

## Definitions And Domain

| Term | Meaning |
| --- | --- |
| `PinnedModelPack` | Compile-time download spec for one role: runtime, format, version, fileName, size, SHA-256, HTTPS URL, license. Not fetched remotely. |
| Production manifest | `PinnedModelPacks.PRODUCTION`, the single source of the release URLs/SHA-256/sizes. |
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
| Manifest entry blank/invalid | unchanged; `NOT_CONFIGURED` status |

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

### Scenario 9: Unconfigured manifest fails closed

Given a pinned entry with a blank URL, blank SHA-256, zero size, non-HTTPS URL, bad hash, or unsafe
fileName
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
  `feature/notes/NotesEntryPoint.kt`, `Navigation.kt` — lazy Hilt graph, qualifier, and application
  scope patterns; no downloader or entry point exists.
- `AndroidManifest.xml` — `INTERNET` is currently stripped with `tools:node="remove"`.
- `app/build.gradle.kts`, `gradle/libs.versions.toml` — no HTTP client dependency; WorkManager,
  serialization, and coroutines are present; MediaPipe 1.2.2 pulls datatransport transitively.
- `app/src/test/kotlin/.../data/ObjectBoxTestBase.kt`, `ModelPackRepositoryTest.kt`,
  `feature/notes/MainDispatcherRule.kt`, `FakeReindexScheduler.kt` — temporary-store JVM tests,
  deterministic fakes, and `runTest` conventions.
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

- No HTTP client, download engine, file store, pinned manifest, status model, or download tests.
- `INTERNET` is stripped; the datatransport CCT backend is still on the classpath and would be able
  to upload once `INTERNET` returns.
- The release URL/SHA-256/size values are not available. The engine must fail closed and must not
  invent them.
- No UI or background lifecycle starts a download; this is deliberate and handed to
  `ai-readiness-states`.
- The planner did not rerun Gradle; the baseline evidence is Session 025/024. The implementer must
  rerun `./init.sh`.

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
  `PinnedModelPacks.PRODUCTION: List<PinnedModelPack>` with one entry per role. The stable fields
  (`role`, `runtime`, `format`, `version`, `fileName`, `license`) may be filled; `sourceUrl`,
  `sha256`, and `sizeBytes` are blank/zero until release.
- Validation is fail-closed: `sourceUrl` must be a non-blank `https://` URL, `sha256` must be 64 hex
  characters, `sizeBytes > 0`, `version` non-blank, and `fileName` safe. Entries must be either fully
  configured or fully blank; a partially pinned entry is rejected.
- A unit test asserts `PRODUCTION` contains no invented/partial pin. The release checklist is in
  `Implementation Notes`; `docs/risks-and-open-questions.md` records the blank-releases blocker.
- No remote manifest is fetched; this is a compile-time pin, so there are no update checks.

### Permissions and datatransport decision

- `app/src/main/AndroidManifest.xml`: replace
  `<uses-permission android:name="android.permission.INTERNET" tools:node="remove" />` with
  `<uses-permission android:name="android.permission.INTERNET" />`; update the comment to say it is
  used only by the one-time model download. Remove the now-unused `xmlns:tools` namespace if no other
  `tools:` attribute remains. No runtime permission, no cleartext config, no broad storage permission.
- `app/build.gradle.kts`: add
  `configurations.configureEach { exclude(group = "com.google.android.datatransport", module = "transport-backend-cct") }`.
  This is the narrowest verifiable option: it removes the only network-capable telemetry backend
  while keeping `transport-runtime` (and its infrequent, non-uploading scheduling classes) available
  so MediaPipe can still link when `embedding-pipeline` arrives. Do not exclude the whole group unless
  a build/link failure forces it, and record that deviation.
- Verification: `:app:dependencyInsight --dependency transport-backend-cct` must report no match;
  the resolved runtime classpath must contain no `transport-backend-cct`; the merged manifest must
  contain no CCT backend component; `aapt2 dump permissions` must show `INTERNET`. This slice does
  not claim to prove zero MediaPipe events; it proves no upload backend exists.

### No UI

- No screen, Settings entry, ViewModel, navigation key, string resource, screenshot, or readiness
  state is added. The Settings "Models" section stays a placeholder.
- The engine is not injected at startup; nothing calls it until `ai-readiness-states` adds a caller.
  Notes therefore have no new startup path, network path, or failure path.
- `ai-readiness-states` will own the setup UI, progress presentation, retry action, and readiness
  state machine, and must consume this engine's `status`/`events` and `ModelPackRepository` rows.
  The later model loader must trust an `INSTALLED` row written by this engine or call
  `verifyInstalled(role)` before loading; it must never load a mismatched file.

## Data And Models

- Add `domain/model/PinnedModelPack.kt` with the pinned spec and
  `toModelPack(state, installedAt): ModelPack`.
- Add `domain/model/ModelPackDownloadStatus.kt` (status + failure sealed types) with no Android
  imports.
- Reuse `ModelPack`, `ModelPackRole`, `ModelPackRuntime`, `ModelPackFormat`, and `ModelPackState`
  unchanged. Only `ModelPack` rows are written, through the existing `ModelPackRepository.upsert`.
- `ModelPackRepository` and `ModelPackRepositoryImpl` are unchanged. No new entity, column, index,
  query, or Flow is required. `app/objectbox-models/default.json` must remain byte-identical.
- The `.part` and final files are outside the database; the filesystem is the resume source of truth,
  so no progress column is added.

## Files

Create:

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
- `app/src/test/kotlin/com/thoughts/app/data/ModelPackDownloadPersistenceTest.kt`

Modify:

- `app/src/main/AndroidManifest.xml` — reintroduce `INTERNET`; update the comment; remove unused
  `tools` namespace if applicable.
- `app/build.gradle.kts` — exclude `com.google.android.datatransport:transport-backend-cct`.
- `ARCHITECTURE.md` — download package/ports, file layout, state mapping, manifest policy,
  permission/datatransport rule, lazy startup.
- `docs/domain-model.md` — Model Pack download/resume/corrupt/cancel rules and edge cases.
- `docs/technical-discovery.md` — `HttpURLConnection`, Range/partial resume, streaming SHA-256,
  app-private models path, no remote manifest, testing seam, permission.
- `docs/risks-and-open-questions.md` — resolve the hosting-policy and datatransport decisions;
  update Download Abandonment/Storage Pressure; add the blank-production-manifest release blocker
  and the no-background-execution handoff.
- `feature_list.json`, `PROGRESS.md` — implementation evidence and status `passing` (implementer),
  never `accepted` (orchestrator only).

Do not modify `app/objectbox-models/default.json`, note sources, screens, navigation, strings, or
`gradle/libs.versions.toml`.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — new `domain/download` port and `ai/download` engine, file layout,
  state mapping, manifest constant, INTERNET/datatransport rule, lazy/no-startup behavior.
- `docs/domain-model.md`: update — download engine semantics for Model Pack State, resume, corrupt,
  cancel, preflight, and sideload verification.
- `docs/technical-discovery.md`: update — concrete client, Range semantics, digest streaming, storage
  path, testing, and permission.
- `docs/risks-and-open-questions.md`: update — hosting policy decided (compile-time pin; URL/SHA still
  a release blocker), datatransport backend excluded, residual risks.
- `CONTEXT.md`: not needed — `Model Pack` and `Model Pack State` already define the vocabulary.
- `AGENTS.md`: not needed — workflow, startup path, and verification commands do not change.
- `CONSTRAINTS.md`: not needed — the file does not exist; the durable rule is recorded in
  `ARCHITECTURE.md`.
- `DESIGN.md`: not needed — no UI in this slice; the Model Setup components are for
  `ai-readiness-states`.
- `docs/build-brief.md`: not needed — product behavior is already documented.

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

## Test Plan

JVM unit tests, no emulator, no real network, no model file:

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
- `PinnedModelPacksTest`: every entry is fully configured or fully blank; configured entries are
  HTTPS, 64-hex SHA-256, positive size, safe fileName, unique roles; no invented placeholder hosts.
- `ModelPackDownloadPersistenceTest` (extends `ObjectBoxTestBase`): a real `ModelPackRepositoryImpl`
  row goes `DOWNLOADING -> VERIFYING -> INSTALLED`, `installedAt` is set, and a corrupt run writes
  `CORRUPT`; the schema/model file is untouched.
- Existing `ModelPackRepositoryTest` and all other suites remain green.

## Verification

Run from the repo root with Git Bash, redirect Gradle output to a log, and use a 600 s timeout:

- `./init.sh` — startup gate; expect `Baseline verification passed.` and `BUILD SUCCESSFUL`.
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` — all suites, including the new download suites;
  no device.
- `bash scripts/gw.sh :app:dependencyInsight --dependency transport-backend-cct --configuration debugRuntimeClasspath`
  — expect no matching dependency.
- `bash scripts/gw.sh :app:dependencies --configuration debugRuntimeClasspath > build/deps.txt` then
  `rg "transport-backend-cct|datatransport" build/deps.txt` — `transport-runtime` may remain;
  `transport-backend-cct` must not.
- `bash scripts/gw.sh :app:assembleDebug`, then inspect the merged manifest and APK permissions
  (`find app/build/intermediates -path '*manifest*' -name AndroidManifest.xml` and/or
  `"$ANDROID_HOME"/build-tools/<version>/aapt2 dump permissions app/build/outputs/apk/debug/app-debug.apk`);
  expect exactly one `android.permission.INTERNET`, no broad storage permission, and no CCT backend
  component.
- `git diff --exit-code -- app/objectbox-models/default.json` — schema baseline unchanged.
- `git diff --check` — whitespace clean.
- No `:app:connectedDebugAndroidTest` or screenshot suite is required because this slice adds no UI,
  navigation, or screenshot reference. If the implementer adds any UI (out of scope), the connected
  and screenshot suites become mandatory.

## Evidence To Capture

- Baseline output/exit code and unit suite totals with the new suite names.
- The progress sequence, `Range` header, 206/200/416 behavior, retry attempt count, preflight block,
  checksum-mismatch deletion/`CORRUPT`, cancellation partial preservation, and `NotConfigured` guard.
- Dependency-insight/dependency-tree output proving `transport-backend-cct` absence.
- Merged-manifest/APK permission output showing `INTERNET` and no new dangerous permission.
- `default.json` diff exit 0; no note/UI/navigation/screenshot changes; no new dependency.
- Durable docs updated and the production-manifest release blocker recorded.

## Risks And Open Questions

- Production URL/SHA-256/size are unavailable. This is an explicit release blocker, not a reason to
  invent values. The engine fails closed and the course demo uses developer sideloading.
- Developer sideloading still needs a verified SHA-256 to use `verifyInstalled`; the release constants
  must be filled locally (uncommitted) or the file can be adopted only after the pin is completed.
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
- No UI means the user cannot start the download in this slice; `ai-readiness-states` owns the
  trigger, progress presentation, retry, and readiness state machine.

## Validator Checklist

- [ ] The complete engine exists: HTTPS request, progress, Range resume, partial file, retry/backoff,
      storage preflight, streaming SHA-256, atomic verify-before-install, and cancellation.
- [ ] Progress, resume, checksum mismatch, retry, preflight, unconfigured-manifest, and cancellation
      are covered by deterministic JVM tests with a fake HTTP client; no real network/model is used.
- [ ] The pinned manifest is injectable; `PinnedModelPacks.PRODUCTION` is the single documented
      constant, is blank/fail-closed, and no invented URL or SHA-256 is shipped.
- [ ] `ModelPackRepository`/entity are unchanged; only `upsert` is used; `default.json` is unchanged.
- [ ] `android.permission.INTERNET` is reintroduced exactly once and only for the download;
      `transport-backend-cct` is absent with command evidence; no broad storage permission is added.
- [ ] No UI, readiness state, Settings entry, strings, navigation, LLM/MediaPipe load, inference,
      prompt, transform, or model update check was added.
- [ ] Notes remain unaffected: no startup injection, no background worker, and failures confined to
      the download status/ModelPack row.
- [ ] Durable docs and `feature_list.json`/`PROGRESS.md` evidence are updated; status is `passing`,
      not `accepted`.

## Implementation Notes

Implemented on branch `feature/model-pack-download` from base `f27870d` with an uncommitted working
tree (implementer session; no commit, no push, no acceptance).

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
- The production manifest intentionally remains blank: both `PinnedModelPacks.PRODUCTION` entries
  have `sourceUrl = ""`, `sha256 = ""`, `sizeBytes = 0` and therefore validate as blank (not
  configured). `PinnedModelPacksTest` asserts the constant is never partial, and `download` returns
  `NotConfigured` with zero requests. No URL or digest was invented.
- The CCT exclusion is the narrow `transport-backend-cct` module exclusion; the whole group was not
  excluded and `transport-runtime` remains available.

Release checklist for the single constant: fill `sourceUrl` with the verified project-controlled
HTTPS URL, `sha256` with the lowercase 64-hex digest of the exact hosted bytes, and `sizeBytes` with
the exact byte length for each role; re-download once and re-hash to confirm; never commit an
unverified or placeholder URL.
