# Feature Implementation Spec: Enforce offline inference

## Source Feature

- `id`: `offline-and-no-network-guard`; `area`: `quality`; status `not_started`.
- Source `feature_list.json`; dependencies model-pack-download, embedding-pipeline,
  summarize-selection and ask-ai-answer-pipeline are accepted.
- Base `d0c2046c737351639719e2368e9a6811dce1a2a0`, branch `feature/offline-and-no-network-guard`,
  sibling worktree of that name, issue44. Date2026-11-18; native sequential role flow.
- Parent baseline passed24s: `thoughts-offline-baseline-scoped-trust.log` in host Temp. A process-only
  temporary JDK truststore resolved host Avast TLS interception; no product/repo/global JDK changes.

## Goal And Job Story

After setup, when I summarize or ask about my private library without connectivity, I want real
local inference and predictable cancel/failure behavior with no AI network request or fallback.
Prove this with a falsifiable guard covering actual native execution, not just fake adapters,
airplane-mode success, StrictMode or traffic byte totals. Keep ordinary Notes-Only Mode usable.

## Non-Goals

No new HTTP library/client stack, cloud fallback, runtime/model/embedding pin changes, downloads,
model picker, diagnostics UI, syscall sandbox installed in production, whole-device firewall or root
requirement. No deferred Ask saving/provenance UI. Output factual fidelity/refusal/language remains
blocked under original semantic features and later qualification; final physical MVP acceptance stays
separate. No weakened or rewritten real grounding assertions. No broad security/benchmark project.

## Relevant Skills

- `.agents/skills/litert-lm/SKILL.md`: reuse the real pinned on-device engine/fresh conversations,
  background owner and cooperative cancellation; no dependency/model selection from examples.
- Planner uses feature-spec. Existing MediaPipe embedding is reused unchanged through production DI;
  CompiledModel/runtime-install skills do not apply. This feature introduces no UI/navigation change.

## Users And Permissions

One local user, existing INTERNET permission retained only for explicit model setup. No new app
permission. Verification uses exclusively assigned emulator5556, never a phone/other emulator.
Test-only process restrictions require no root and never alter global emulator seccomp/firewall.
Model provisioning uses already hash-verified cached files, not an app or host download.

## Acceptance Scenarios

### 1. Actual successful local operations

Given exact installed packs and prepared synthetic notes, verified airplane mode and Wi-Fi/data off,
when running the production summary and Ask generators, then native model initialization/generation
and real query/document embedding/retrieval execute and produce nonblank completed text. Verify
app-owned nonempty context/source identities at the native request boundary; completion sources must
follow the existing mapping (an exact model refusal legitimately clears them). Native evidence proves
this is not an unavailable
or fake-only path. These assertions certify execution/privacy, not correctness of the generated facts.

### 2. Cancellation and failure have no fallback

Given actual generation has entered native execution/streaming, when cancelling each operation,
then the collector cancels, native cleanup finishes and partial output is discarded by the existing
ViewModel contract; a later real operation still works without a network request. Given an unavailable
required pack in a fresh process before native initialization, then the real adapter reports its
existing typed failure with zero HTTP calls and no alternative remote/text generator. Do not test
missing files only after a cached engine has already bypassed its initial preflight.

### 3. A guard that catches attempted native traffic

Given the same no-network guard used for real operations, when separate disposable positive-control
processes attempt Java networking and direct native networking/DNS, including a worker thread created
before guard installation, then the attempt is observably rejected before network execution and the
host recognizes the precise expected guard failure. Afterwards a fresh process running real AI
passes under that same effective guard. A failed process or skipped native initialization cannot
be counted as a successful zero-network AI run. Zero successful bytes is never sufficient evidence.

### 4. Notes-only and setup separation

Given no installed packs and offline connectivity, when creating/editing/searching/deleting notes
and opening the existing model-required AI gates, then notes work normally, no model/native work
starts and no implicit download/request occurs. Existing explicit licensed model-download functionality
retains its contract and default fake tests; this feature does not disable INTERNET or all HTTP.

## Repository Research

Inspected AGENTS/CONTEXT/PROGRESS/feature list, build-brief/domain/technical/risks/DESIGN and architecture
boundaries. Current AGENTS supersedes older discovery references to deferred answer saving/provenance.
Concrete main paths are relative to `app/src/main/kotlin/com/thoughts/app/`:

- `domain/download/ModelPackHttpClient.kt`, `ai/download/HttpUrlConnectionModelPackHttpClient.kt`,
  `ai/di/ModelDownloadModule.kt`: sole app-owned network seam; actual HttpURLConnection request begins
  in execute on IO. Source search found no second main-code HTTP/socket stack.
- `ai/download/ModelPackDownloader.kt`, setup coordinator and compiled pins: explicit setup owns GET,
  installed-file adoption/verification, Range and retries. Graph creation alone starts no download.
- `ai/inference/LiteRtLmEngine.kt`, `ai/embedding/MediaPipeTextEmbedder.kt`: lazily loaded real CPU
  runtimes on dedicated executors, no HTTP dependency. `NativeLlmTestObserver` already has a debug
  callback and release no-op; use it without logging synthetic prompt bodies in ordinary app logs.
- `ai/summarization/LlmSummaryGenerator.kt`, `ai/answering/LlmAskAnswerGenerator.kt`, hybrid retrieval:
  real generators and empty/failure paths. The accepted pipeline source/lifecycle behavior remains.
- `app/build.gradle.kts` excludes transport-backend-cct in all configurations and applies the existing
  fail-closed MediaPipe logger transform. buildSrc tests inspect the real pinned AAR transformation.
- Instrumented RealSummaryDeviceTest, RealGroundedAnswerDeviceTest and retrieval fixtures demonstrate
  provisioning/DI but are separate tests; the latter correctly still fails semantic acceptance.
- Manifest keeps INTERNET for model setup and disables Android Backup; no permission change needed.
- Parent inventory:5556 is x86_64 user build, ro.debuggable0; no su/strace/tcpdump/perf available and
  no tracefs access. Root firewall/tracing proof must not be assumed. Installed NDKs28.2/29 are available.

## Technical Approach And Guard Contract

### A. Bounded feasibility check, before broad implementation

Prototype a small androidTest-only JNI guard and one positive control. A process-local seccomp BPF
filter with no_new_privs and successful SECCOMP_FILTER_FLAG_TSYNC can cover existing/future threads
and native calls without root. Verify installation result exactly, ABI/syscall coverage and actual
positive-control rejection on the assigned emulator. If the kernel/runtime forbids it or ordinary
local IPC cannot coexist safely, report a concrete BLOCK rather than substitute fake-only proof,
StrictMode, byte counters or an unreviewed weaker filter. Do not spend this feature building a
universal monitor; one bounded emulator ABI and test-process mechanism is sufficient.

### B. Strict native guard, isolated to disposable instrumentation processes

Use a tiny C/JNI source under `app/src/androidTest` built with an installed NDK for the actual test
ABI, packaged solely in the test APK. Test setup loads/installs it only after an explicit opt-in,
before first engine/embedder initialization or generation. Do not add native build artifacts/source
or callback/guard installation to main/debug/release APKs. No CMake/plugin/runtime dependency upgrade.

The guard must fail closed on network attempts, even if libraries would catch normal IO exceptions:
prefer SECCOMP_RET_KILL_PROCESS for forbidden calls and recognize SIGSYS distinctly at the host.
Cover Internet socket creation and existing socket connect/send/sendmsg/sendmmsg paths, IPv4/IPv6,
DNS resolver/proxy traffic and threads already present. Audit syscall/ABI variants and inherited file
descriptors; a socket-creation-only guard cannot prove zero attempts on pre-existing sockets.

AF_UNIX is used by Android logging/system IPC and by DNS/proxy paths. A blanket filter may produce
benign local-IPC false positives; investigate precise syscall/descriptor use before claiming success.
Do not allow all AF_UNIX/connect/sendmsg just to make tests pass or silently ignore inherited Internet
fds. If a narrowly justified local-descriptor allowance is necessary, prove its fixed local endpoint,
exclude DNS/proxy/delegated networking, and test adversarial native DNS/existing-fd controls. If this
requires a complex broker/interposer or leaves gaps, stop at the feasibility BLOCK with exact evidence.
No claim of protection against arbitrary unreviewed Binder brokers; source/runtime dependency audit
must confirm AI paths do not delegate network work to another process. Document the tested boundary.

Separate positive-control processes must cover Java URL/socket, direct native IPv4/IPv6 connect/send,
native hostname/DNS path, pre-existing network fd and pre-existing worker thread as applicable to the
implemented filter. Use synthetic reserved addresses/names; guard intercepts before egress, no real
external server/HTTP response is needed. Controls must demonstrate guard-triggered failure, not a
radio/DNS/network timeout, caught IOException or arbitrary process crash. Record installation marker,
covered ABI, attempted operation and expected signal/result; inspect raw instrumentation/logcat.
Run controls separately because filters are irreversible and expected process death is intentional.

### C. Existing app-owned HTTP seam and static boundary checks

Instrument the existing ModelPackHttpClient boundary with a minimal debug-only attempt observer /
fail-on-request hook and release no-op, or equivalent injectable audited existing port. Install it
around the real test graph so any app HTTP request increments/fails before opening a connection.
A positive control must show this hook catches a request. No URL/body/question logging, new HTTP
client library or replacement fake engine. Native syscall proof remains mandatory because this seam
cannot see arbitrary native networking. Preserve licensed explicit setup/download behavior.
Add a focused architecture/regression guard preventing new app-owned HTTP/socket APIs outside the
model-download package, and preserve existing MediaPipe bytecode/CCT exclusion checks.

### D. Real-runtime offline test flow

Add an opt-in RealOfflineInferenceDeviceTest plus a small host runner with explicit serial/log paths.
Use separate fresh-process modes for success, cancellation and cold unavailable-model failure to
avoid engine-cache false evidence. Apply the strict guard before any native initialization, not only
after warm-up. Exercise production DI with installed packs/real tiny synthetic note chunk+embedding
fixtures. Assert summary and Ask both reach native generation and nonblank completion; Ask must have
supplied context source identities and real retrieval, not the deterministic empty-context shortcut.
Do not require final nonempty source chips if the real model emits its exact refusal: actual nonempty
context plus GENERATING/native-call evidence proves the path without certifying semantic quality.
Cancel after observed native activity/first delta, await cleanup and assert a later actual operation
completes. Assert ViewModel partial/source reset through focused deterministic tests where needed.
Missing-pack failure mode changes only disposable fixture metadata, preserves model files, and restores
it afterward; no network fallback or auto-setup. Tests log only versions/counts/stages/timing/booleans.
Never loosen the original grounded bilingual suite or run it expecting semantic failure as a green gate.

Capture prior airplane/Wi-Fi/data settings, enable airplane and explicitly disable Wi-Fi/data using
available shell commands, verify actual connectivity/radio state, run positive controls and actual
operations, then restore settings in host finally/trap even when a child process dies. Cancel/await
owned fixture work and force-stop only the disposable target app processes after each mode so guards
cannot leak into normal app use. Do not modify global firewall/JDK/ADB settings or the other emulator.

## Expected File Changes

- New androidTest offline fixture/guard wrapper/JNI source and positive-control instrumentation modes.
- New focused host runner under scripts (PowerShell or Git Bash), with serial, mode, logs and cleanup.
- Minimal optional build task/source-set packaging in app/build.gradle.kts for androidTest-only native
  library, deriving installed SDK/NDK paths; do not hardcode host paths or make default builds need NDK.
- Minimal debug/release HTTP observation seam and existing HTTP boundary invocation if necessary;
  focused default tests for boundary/source architecture, lifecycle/failure and Notes-Only behavior.
- No UI/resources/model schema/pin/dependency changes; regenerate screenshots only if a real UI change
  becomes necessary (not expected). No generated .so/object/host truststore/model bytes committed.

## Visual Design And Durable Docs

No UI changes or new design asset. Existing setup gates/offline chip/Notes-Only flow remain as designed.
Update ARCHITECTURE and technical/risk docs with audited network boundaries, test-only native guard,
positive-control limitations and reproducible opt-in command. Domain docs change only if behavior
changes. Update feature_list/PROGRESS with current source revision/hash and actual raw pass/fail;
AGENTS/init/CONSTRAINTS need no change unless a real reusable verification rule is introduced.
The init startup gate remains non-blocking and never runs expensive real models/services.

## Implementation Tasks

1. [ ] Prove bounded native-guard feasibility/coverage with a real positive control; report BLOCK if unsound.
2. [ ] Add isolated test-only build/runner and existing HTTP/static boundary checks with positive controls.
3. [ ] Add real offline production execution/cancel/cold-failure modes and deterministic default tests.
4. [ ] Execute assigned emulator gate with cached models, restore device state, inspect release isolation.
5. [ ] Record raw evidence/docs and passing only after actual gates; independent validator owns verdict.

## Verification Plan And Evidence

- Baseline already passed. Gradle calls use `timeout 600 bash scripts/gw.sh ... > <log> 2>&1` and tail
  inspection. Parent's temporary process JAVA_TOOL_OPTIONS truststore recipe may be reused for host
  Gradle TLS only; no repository/JDK/cert validation weakening. No model/SDK downloads are needed.
- Run `:app:testDebugUnitTest :app:lintDebug` after affected changes; architecture/boundary tests must
  be meaningful positive/negative cases. Default tests never load native guard or real models.
- Compile/install needed debug/test APKs and verify native guard exists only in test APK, never debug
  app/release APK. Build release separately when needed to inspect that packaging boundary.
- `ANDROID_SERIAL=emulator-5556` exclusively, confirmed available. Host cached models under
  `C:/Users/JP/AppData/Local/Temp/opencode/thoughts-models`: gemma3-1b-it-int4.litertlm584417280bytes,
  SHA2561325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be;
  embedding_gemma.task183816181bytes,
  SHA256913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad.
  Reverify host/device hashes and seed matching rows/license through disposable opt-in fixtures.
- Install/provision after default connected tasks that might uninstall app/model data; use direct
  instrumentation for real modes. Host runner must parse result counts/status/expected guard signals:
  adb exit0 is not test success; skipped/unexecuted/failed real cases cannot pass.
- Run focused existing Notes-Only/navigation E2E on assigned emulator; instrumented Compose tests are
  the persistent UI harness. Broad unchanged screenshots/default-device reruns need not be repeated.
- Capture raw positive controls, guard installation/coverage, all real mode results, actual emulator/
  Android/ABI/app/runtime/model versions, source fingerprint, radio before/during/after snapshots,
  HTTP attempt count and successful actual-runtime stages. No production content in logs.
- Check git diff --check, unchanged schema/pins/manifests/runtime deps, excluded CCT backend and real-AAR
  logger guard. No model quality claim; final physical acceptance stays pending.

## Primary Research And Validator Checklist

Linux seccomp semantics/TSYNC/irreversibility:
https://man7.org/linux/man-pages/man2/seccomp.2.html and
https://github.com/torvalds/linux/blob/master/kernel/seccomp.c . These justify the proposed mechanism;
actual Android/kernel installation and positive controls are mandatory evidence, not assumptions.

- [ ] Guard catches attempted Java/native/DNS/existing-fd/thread traffic, not only transmitted bytes.
- [ ] Same effective guard covers cold initialization, real success, cancel and failure; no silent gap.
- [ ] Real summary/Ask output and context sources reached native runtime, no fakes/empty-context shortcut.
- [ ] HTTP seam/static/telemetry checks supplement rather than replace native proof.
- [ ] Test library isolated, device restored, default tests deterministic, raw failures interpreted honestly.
- [ ] Notes-Only works; explicit setup still supported; no semantic acceptance/fixture relaxation.
