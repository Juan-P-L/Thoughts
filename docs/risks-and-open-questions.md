# Risks and Open Questions

## Blocking Next Phase

No unresolved product decision blocks closing this discovery revision. The 2026-11-12 scope is recorded in `docs/build-brief.md`; the reviewed implementation baseline is local `main` at `90a682a` with accepted `summarize-selection`. The working tree was clean before this review, so no prior local documentary proposal was assumed approved.

Implementation and final acceptance still need the evidence below. These are risks and verification needs, not a task plan. Harness reconciliation and feature planning require the next phase; existing feature statuses/specs have not been changed here.

## Implementation-Time Questions

- Identify the compatible physical acceptance phone and record Android/app/model versions. No Redmi Note 8 Pro requirement or new hard RAM threshold was agreed.
- Agree on a small Spanish/English set of source notes, expected summary facts, and questions with expected source support, including insufficient-context cases. This replaces the mandatory 20-30-question algorithm comparison; it does not remove hybrid retrieval.
- Establish why a new execution after a UI-language change can use the prior language. Distinguish existing drafts, retained sessions, Retry, and new sessions; inspect effective locale, source/language snapshots, request prompts, actual generation invocation, and runtime lifecycle before attributing it to caching.
- Validate real-model factual fidelity of the implemented v2 source sections on the small bilingual fixture set. Isolation and safe assembly are covered structurally with fakes; no relatedness classifier or unrelated-input rejection is introduced.
- Verify MediaPipe document/query formatting, the 512-token embedding input limit, float-vector normalization, and initialization without restoring the excluded upload backend.
- Hybrid ranking itself is built (`hybrid-ranking`): `raw / maxRaw` lexical normalization, clamped `1 - distance` semantic similarity, literal `0.4`/`0.6` weights, the inclusive `0.4` floor, chunk union with a 3-chunks-per-note cap, and a 6-by-default / 8-maximum context inside the 1,336 estimated-token budget. Answer source mapping and grounded-answer wiring remain (`ask-ai-grounded-answer`). Tune only as needed for the agreed cases; exhaustive parameter/recall studies are later work.
- Keep the previously defined recovery contract for interrupted indexing, imports, model/index version changes, storage failures, and explicit resumable reindex. The proposed manual-only reduction was not adopted.
- Review focused accessibility evidence for the retained flows: labels, TalkBack, completion/error announcements, Stop, 48 dp targets, contrast, 320 dp width, and large text.

## Later / Not MVP

- Key insights, Action items, Timeline, and the dedicated Generate note action; their controls must be absent from the reduced MVP. Saving summaries and Ask AI answers as Generated Notes remains included.
- New conversational capabilities, follow-up controls, persisted Ask AI sessions, and cross-session memory. Keep the previously defined question/answer flow.
- Advanced diagnostic screens, score inspectors, expanded metrics, and debug exports. Preserve basic readiness/index state, actionable errors, reindex, and existing local logs without note text or questions.
- Exhaustive latency, memory, thermal, battery, and scale benchmarks; large-library stress suites; Macrobenchmark/Baseline Profile setup; exhaustive lexical/semantic/hybrid comparisons and HNSW parameter sweeps.
- Alternative models, larger generation contexts, and CPU/GPU comparisons unless a reproducible MVP blocker warrants reopening a choice.
- Cloud sync, cloud backup, accounts, collaboration, sharing, and multi-device continuity.
- Voice, audio, images, OCR, vision, attachments, rich-text/block editing, folders, plugins, note version history, and a trash workflow.
- Editor AI expansion (rewrite, continue, improve), automatic titles/tags, web/desktop/iOS, tablet-first or foldable-specific layouts, custom model import, training, and fine-tuning.
- Model update checks, background download notifications, metered-network automation, third-party export formats, telemetry, analytics, and cloud crash reporting.

## Assumptions

- One person uses one device, without accounts or shared-resource permissions. The device owner operates setup, backup, and recovery.
- Notes remain usable without models and during AI/index failures. The index is disposable; rebuilding it never deletes notes.
- The pinned Gemma 3 1B IT INT4 QAT and EmbeddingGemma 300M remain the chosen stack. Their roughly 0.7 GB download and the existing 1.5 GB free-space recommendation remain acceptable.
- Generation retains the existing 2,048-token budget and CPU default. Real-device Spanish/English quality and runtime coexistence still require evidence.
- Final acceptance is functional and qualitative on a compatible physical phone in airplane mode: grounded, faithful output, responsive UI, usable cancellation, and no crash/OOM/ANR. Observed timings are informative; previous numeric thresholds are no longer gates.
- A small agreed bilingual fixture set with expected facts/sources is sufficient for MVP quality review. Exhaustive benchmarking is deferred.
- Existing capacity estimates of 2,000 notes/10,000 chunks are planning context, not a required stress benchmark or a newly validated capacity guarantee.
- English remains the document/code language; UI and new AI executions support Spanish and English.
- Existing Stitch assets are inspiration; `DESIGN.md` supplies the written visual/accessibility baseline without expanding the action set.

## Risks

### Summary Fidelity and Source Separation

The source-isolated `summary-v2` implementation preserves source identity structurally:
each model request uses one note or its own partials, and application code owns ordered headings.
This prevents cross-source prompt/reducer mixing but does not prove the model preserves every fact
or never hallucinates within a source. Compression can still lose detail. Per-source requests
increase latency and aggregate output with selection size; existing streaming/Stop and per-request
limits remain, without truncating later sources. A bounded reduction that cannot fit fails the
whole job. The small EN/ES fixture helper records expected facts and forbidden attribution for
related/unrelated and long-input cases. No model was provisioned on the available emulator;
real semantic QA is unrun and remains in final physical-device MVP acceptance.

### Language Can Be Retained by Session State

`Navigation.kt` reads the locale into the prompt ViewModel factory; `TransformPromptViewModel` stores a constructor language and reuses it on Retry. This is an investigation lead, not a confirmed root cause. The generator includes language in all prompt stages, and the runtime reuses the loaded model but creates a new conversation per request. Neither reuse nor the cache directory proves a stale-response cache. Each new execution must take the current UI language; running work and existing drafts retain their initial language. Identical valid text alone is not a failure.

### Physical-Device Quality and Runtime Coexistence

Accepted summarize evidence includes an opt-in real-model run on an emulator, not completed physical-device acceptance. Spanish/English quality, responsiveness, cancellation, and coexistence of the LLM and embedder remain unproven on the selected acceptance phone. Record actual device/revision/model details and observed timings with the full offline loop. No particular Redmi, GPU path, numeric timing threshold, or exhaustive thermal/battery campaign is required.

### Product READY and Partial Index Coverage

`EmbedNoteUseCase` publishes `embeddingModelId` and `hnswIndexVersion` after storing current vectors, making `READY` reachable with both installed packs. Marker presence establishes usability rather than full library coverage: later retrieval must tolerate `CHUNKED` notes. Transform still needs only the language pack. The backlog is bounded at 50 per installation trigger; Settings now provides an explicit full snapshot rebuild for larger libraries. Startup/durable recovery remains the separate planned recovery feature.

### Engine Warm-Up Is Still a Metadata Handshake

`InstalledPackEngineWarmup` checks installed rows against pins without loading a runtime. Summarize loads the LLM lazily; visible `Warm` does not prove that model initialization has completed. Keep the existing planned loader integration and visible failure/cancellation contract. Existing model reuse should not be removed just to force different output.

### Retrieval and Grounding

Home search is a separate title/body matcher and proves no Ask AI ranking quality. Hybrid retrieval now has a working HNSW nearest-neighbour read (`hnsw-semantic-retrieval`): 768-dimensional COSINE ANN with `min(limit * 4, 50)` bounded candidates, `modelId` filtering, `(distance, chunkId)` deterministic ordering, and `INDEXED`-only source mapping. The separate model-free lexical scorer computes bilingual BM25-lite. The fusion stage (`hybrid-ranking`) now normalizes lexical scores as `raw / maxRaw` over the fixed 20-candidate pool and semantic scores as `(1 - distance)` clamped to `0.0..1.0`, fuses them with literal `0.4`/`0.6` weights without renormalizing a missing modality, keeps scores `>= 0.4`, unions duplicate chunk ids, caps chunks at 3 per note, and fills 6 chunks by default (maximum 8) inside the 1,336 estimated-token budget. Ask AI wiring, strict prompt assembly and the empty-context bypass are implemented in `ask-ai-grounded-answer`; semantic answerability still depends on the model. The small bilingual fixture set must cover names/dates and insufficient context. If no source is usable, return the existing insufficient-information response without calling the LLM. A SQLite FTS5 sidecar remains a later fallback, not a new MVP dependency. Residual risks: the weights and the `0.4` floor are starting values from discovery, not an evaluated sweep; relative lexical normalization makes the strongest lexical hit `1.0`, so a query sharing one rare token with one note can pass on lexical-only evidence; semantic-only evidence is strict (about `0.667` similarity is needed), so paraphrase matches can under-fill the context; `CHUNKED` notes without vectors can appear only as the strongest lexical match; the budget can legitimately return fewer than 5 chunks; sequential semantic-then-lexical reads add latency and are not atomic, so a concurrent edit can make the two pools' metadata differ (the later lexical read wins); ANN recall on tiny libraries is expected but must be reported, not loosened; post-filtering can return fewer than `limit` hits when the candidate budget is consumed; combining the HNSW condition with `modelId` is supported in ObjectBox 5.4.2 but the Kotlin-side filter remains a guard; no caching or persistence of results. Real bilingual quality is still unproven: the opt-in emulator gate shows the agreed EN/ES sources and supporting facts, while final airplane-mode acceptance remains on the physical phone.

### Index Drift and Corruption

Edits, imports, model changes, or process kills can leave stale or partial indexes. Keep content hashes, atomic replacement, version markers, explicit resumable rebuild, and the previously planned recovery for interrupted work. Notes stay available during recovery. Broad stress testing is deferred; recovery behavior is not.

### Interrupted Chunk Indexing Has No Recovery Sweep
Chunking runs in-process on an application coroutine scope. A kill after the `INDEXING` write but
before `CHUNKED` can leave a note `INDEXING`; a kill before the scheduled pass runs leaves it
`STALE`; an imported note stays `NOT_INDEXED`. This slice has no startup sweep and no automatic
retry, so those notes are only reindexed on their next edit. Mitigation for the slice: the note stays
usable, state is honest, the editor schedules a pass after every successful changed save, and the
body-guarded compare-and-set prevents an old pass from overwriting a newer save.
`index-rebuild-and-resilience` must add the startup recovery sweep (or a WorkManager enqueue) before
claiming automatic recovery; `embedding-pipeline` consumes `CHUNKED` notes through the `ReindexScheduler` seam. Its WorkManager retries resume interrupted embedding `INDEXING`, but chunk-only interruptions and unscheduled notes still need the planned startup recovery sweep.

### Download and Storage Failures

The application-scoped download survives leaving setup but not process death; a persisted partial resumes with Range on the next session. Missing/corrupt packs, storage pressure, and native initialization failures must leave notes usable and expose actionable retry/setup. Existing size/SHA-256 checks, HTTPS, immutable pins, atomic installation, and storage preflight remain. `File.getUsableSpace()` is advisory; writes can still fail. No ETag/If-Range support or background notification is promised.

### Privacy, Licensing, and Distribution

Inference remains offline after setup. Logs must not contain note bodies or questions; the MediaPipe upload backend remains excluded. The existing Gemma notice, terms, and local license-acceptance gate remain. Public distribution is outside this prototype scope; any visibility, distribution-channel, or commercial-use change still requires the previously recorded model/ObjectBox license review. This discovery revision makes no new license determination.

### Existing Data and Session Limits

Autosave retains its documented 500 ms process-death window. Transform selection is session-scoped, lists all active notes independently of Home filters, and resets on process death. Interrupted AI drafts are not resumed or saved; provenance snapshots survive source deletion. Android backup remains disabled; export/import is user-managed plain ZIP backup. These accepted limits remain documented in `docs/domain-model.md` and `ARCHITECTURE.md`.

### Build and Test Boundaries

ObjectBox code generation still requires legacy kapt and disabled configuration cache; the host native test library is generated per machine. Default tests must not download models or start real inference. Navigation/selection tests use an explicit composition-root generator override from an debug-only activity, also after recreation, rather than an unsupported-preset workaround. Keep the opt-in real-model/download gates and serialize device-backed tests unless devices are exclusively assigned.

## Resolved

- `summarize-selection` is accepted and merged into reviewed local `main` through PR #22. It already supplies generation, editable draft, cancellation, and transactional save with source snapshots. The revised summary/language behavior is not yet implemented or accepted.
- Storage, Markdown editing, tags/filtering, prefix Home search, backup v1, deterministic chunking/CAS, Transform selection, pinned model download, and capability-aware readiness are accepted. Detailed contracts and evidence remain in the domain/technical documents, architecture, specs, and validation records.
- Stack choices are established: single `:app` module, Hilt, ObjectBox, Navigation 3, LiteRT-LM, MediaPipe, Java 21, and the pinned dependency versions. They are not unresolved discovery questions.
- Model hosting and exact pins are settled: the app downloads Gemma 4 E2B IT from the official immutable Hugging Face revision and the EmbeddingGemma task from the official versioned MediaPipe path, so no pack is mirrored in a project release. The required notices, licence texts, and explicit download acceptance are in place. No remote manifest or update check is introduced.
- The reduced scope, per-source summary format, per-execution language rule, unchanged recovery scope, device flexibility, and small functional/quality acceptance set were agreed in this discovery interview. No harness or feature status was changed.

## Verification and Research Still Needed

These are evidence needs for the agreed product, not implementation tasks or a reordered backlog:

- Reproduce the reported stale-language behavior and distinguish state/snapshot/request/runtime causes; check new sessions and Retry in both language directions.
- Review the agreed bilingual expected-output/source cases with real models, including unrelated and long-input summaries and insufficient-context Ask AI questions.
- Verify embedding formatting, vector correctness, hybrid retrieval, and source support without an exhaustive parameter or algorithm benchmark campaign.
- Run the complete offline loop on the chosen physical phone, including setup, notes, indexing, summarize, Ask AI, save/provenance, backup, accessibility, and the existing planned recovery paths. Record contextual timings and device/revision/model details.

### Pinned MediaPipe Bytecode Coupling

The excluded CCT telemetry backend exposed an initialization failure in tasks-core 1.2.2. A build-only, all-variant AGP transform now routes the exact public logger factory's sole Proto call to the library's existing Dummy logger. The build fails closed on method/call drift. AGP/ASM/tasks-core upgrades must rerun the real-AAR guard, inspect transformed pre-dex bytes and prove real pinned-model document/query inference. Default fake tests alone cannot prove packaged native behavior.

### Embedding Residual Concurrency and Budget Limits

The 512-token estimate is heuristic; MediaPipe exposes no tokenizer. Long chunks lose tail text at a word boundary, mitigated by chunk overlap. An unused same-body chunk replacement racing after the final chunk-set check could leave orphan vectors; current changed-body save paths invalidate chunks/embeddings transactionally. A native handle stays process-scoped. Pack removal after worker preflight still produces an honest guarded failure at first load. Physical LLM/embedder coexistence and the agreed bilingual offline acceptance remain required.

### Raw Embedding Artifact Was Missing Its Tokenizer

The mandatory native gate found that the previous raw `.tflite` cannot initialize SentencePiece preprocessing. The official versioned MediaPipe task bundle now pins the identical TFLite weights plus the required tokenizer/manifest; exact task and entry hashes are recorded in technical discovery and the feature spec. Old installed raw rows are stale under `matchesInstalled`; setup must download or verified-adopt the task. Old files are not automatically deleted. The source is the explicit official `/1/` artifact rather than `latest`; no remote update policy is introduced. Future pin changes must verify complete tokenizer/model compatibility with real inference. Historical accepted download evidence remains evidence of the original raw artifact, not a claim of native embedding compatibility.

### Lexical Full-Corpus Cost and Linguistic Limits

The lexical scorer scans and hashes the complete eligible corpus inside a coherent read snapshot before background scoring, with no raw substring prefilter. This preserves accent-folded/title-only matches and complete IDF statistics, but its CPU, memory and read-transaction duration grow with the library. No capacity guarantee or exhaustive benchmark has been established. Later optimization must preserve corpus statistics and source validity; FTS5 remains a later fallback.

Version-1 normalization folds ñ to n (`año`/`ano` collide), and proper names equal to conservative stopwords cannot match those tokens. There is no stemming, synonym, translation, prefix/phrase or date parser; dates split into numeric components without semantic date equivalence. Synthetic ES/EN name/date fixtures prove deterministic mechanics, not final agreed physical-device retrieval quality. The atomic manifest transform prevents the two existing index writers from erasing concurrent lexical markers; unrelated replacement upserts remain explicit whole-row operations.

### Grounded Answering Residual Limits

Production Ask now uses validated hybrid context and the pinned generation model. Empty usable
context deterministically returns a localized refusal without generation; nonempty related context
is not proof of answerability. Strict JSON-separated prompts reduce instruction confusion but do not
guarantee resistance to adversarial note instructions or hallucinations by the small model. Sources
are the exact application-owned supplied context, not per-sentence verified citations. Exact model
refusals claim no supporting sources; differently worded refusals may retain their context sources.

Revalidation reads notes and chunks before freezing, not one cross-repository atomic snapshot. A
concurrent edit after those reads may leave the completed draft based on its earlier valid evidence;
its frozen title/excerpt remains inspectable and source opening reads the current active note. The
character-based 2,048-token estimate is not the native tokenizer. Fake UI tests prove mechanics only;
real bilingual output/source/refusal tests and final physical acceptance remain required. Saving is
still `save-answer-as-note`; final airplane-mode/TalkBack acceptance is not implied by emulator tests.

### Actual Ask Quality Blocker (2026-11-17)

The implemented strict grounded pipeline is not accepted: its real pinned-model synthetic gate
fails supported English/Spanish launch-review facts and transfers a two-demo count into an absent
attendee count. Current reconstructed request snapshots contain the exact correct Friday/viernes
source, current question and proper language within the budget; they use the same production adapter
and real retrieval/storage with a recorder immediately before native generation, not native-call
interception. Both empty-context bypasses pass. Two scoped prompt refinements did not resolve the
semantic failure; no retrieval/model change or criterion relaxation was made. Capacity/caching is not
established as root cause. Feature remains blocked for independent audit and a concrete repair decision;
all raw native logs and private synthetic outputs/requests are linked from Session046.

### Physical Native Boundary Diagnosis (2026-11-17)

The physical phone reproduces failed grounded answers with the exact pinned bytes used on emulator.
A debug-only opt-in observer records actual createConversation/sendMessageAsync arguments: retained
facts, execution language, fresh history, output cap and sampler match expectations. Pinned SDK source
also shows expected Gemma3 role handling. Generic unrelated few-shot/alternate-fact probes still transfer
counts between entities and produce mixed language. This strengthens the case for generation-model
qualification, but does not establish capacity or caching as the sole cause. No probe protocol was
adopted in production, and semantic acceptance remains blocked. A developer-only pin/build comparison
can evaluate alternatives without introducing a product multi-model downloader; no candidate was
selected, downloaded or installed. Current owner discussion of pipeline/quality separation is analysis,
not a change to acceptance or dependencies. See Session047 for privacy-preserving physical evidence.

### Owner-authorized Sequencing Without Semantic Acceptance (2026-11-17)

The owner approved a pipeline/quality contract split after actual native-boundary observation and
physical/emulator probes reproduced unsupported entity/count transfer, false refusals and mixed
language. These findings justify reopening a bounded generation-model choice at the end of app
implementation; they do not establish model capacity or caching as the sole cause. Existing failed
fixtures and independent BLOCK remain intact. No more open-ended prompt tuning is implied.

`ask-ai-answer-pipeline` requires independent engineering/security verification. `generation-model-
qualification` (id `generation-model-qualification`) must use real bilingual supported/unsupported
facts and summary-language/source cases, integrate a passing production choice and record exact
artifacts/configuration. A comparison report or fake green suite is insufficient. No production
model picker is planned. Final MVP explicitly requires original grounding, qualification and summary
language; separating Save and no-network work must never bypass those semantic gates.

## Normal manual rebuild scope resolved (2026-11-17)

Settings now exposes real model/index status and an embedding-preflighted full snapshot rebuild,
including libraries above the backlog cap, with actual outcome progress and explicit cancellation.
The ordinary manual-control gap is closed by this implementation pending independent validation.
Progress remains process-local. Interrupted startup sweep/durable resume, import/model-version
recovery, corrupted/missing index data and storage-full recovery remain unaccepted in
index-rebuild-and-resilience; do not equate this normal manual run with that broader contract.
The model grounding/language blockers and final physical offline acceptance are unchanged.

## Offline inference verification (2026-11-18)

App-owned HTTP remains confined to explicit model download via ModelPackHttpClient. A debug-only attempt observer runs before HttpURLConnection access; release is a no-op with no capture state. Default architecture/positive-negative HTTP tests guard this boundary and the existing MediaPipe CCT/logger exclusions remain intact.

scripts/verify-offline-inference.ps1 is an opt-in host runner with explicit serial/modes/log directory, verified airplane/WiFi/data/default-network state and finally restoration. It runs disposable instrumented processes. An explicitly opted-in x86_64 NDK task packages a seccomp JNI library only in androidTest, never the app debug/release APK and never required by default build tasks. The filter is irreversible per process, requires TSYNC success and positive controls; the runner distinguishes expected SIGSYS from ordinary crashes and rejects skipped/unexecuted real modes. Review the spec for exact invocation/build options and PROGRESS for raw evidence.

The audited guard covers native Internet calls and inherited socket descriptors, with only a protected connected logdw descriptor allowance. SecureRandom/UUID platform prewarm avoids late local entropy initialization, without warming AI runtimes. This is bounded proof for the actual x86_64 runtimes/dependency graph and test window, not protection against arbitrary unreviewed Binder brokers or all future Android code. Source/dependency checks complement rather than replace actual real-runtime proof. Semantics, output language and final physical-phone acceptance remain separate gates.
## Recovery boundary (2026-11-19)

`index-rebuild-and-resilience` adds finite startup/import/install recovery and durable explicit rebuild intent. Installed pack auditing hashes locally without network; derived-row/version damage can be rebuilt from notes. ENOSPC can also prevent recording failure/checkpoint updates, so no successful write is promised until storage is available. Structural corruption of the primary ObjectBox store (which contains notes), arbitrary physical HNSW damage, and hardware failure require separate recovery/backup handling. Model output quality is unchanged and still requires qualification.

## Bounded generation qualification branch findings

No candidate was selected; productionpins/runtime remain unchanged. Working-branch summary-v3 separates JSON data/instructions and measures escaped input budgets before word-boundary-safe mapping. Retry captures rendered UI language at execution. These mechanical repairs are self-verified only; failed model semantics and original feature acceptance remain unresolved. Detailed bounded matrix: docs/artifacts/generation-model-qualification/evaluation.md.

## Qualification follow-up under clarified language scope (2026-11-20)

Owner selected Gemma4 E2B and clarified same-language EN/ES acceptance. Prior seven-easels English-to-Spanish failure remains valid translation-limit evidence, but does not decide the unexecuted Spanish-note-to-Spanish-summary case. Qualification remains blocked pending a new declared same-language set and verified production integration; no quality acceptance is inferred. Cross-language retrieval/translation and mixed selections are best effort with visible guidance. Current app still lacks explicit device-independent language Settings. UI setting/guidance, per-execution snapshots, real outputs, cancel/recovery and final phone acceptance remain pending; no new model search is required.

## Current integrated generation configuration (2026-11-21)

Gemma4 E2B IT standard artifact is integrated in the feature branch with immutable official source, exact2,588,147,712bytes/SHA256181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c and Apache License2.0. EmbeddingGemma183,816,181bytes and its Gemma Terms acceptance remain unchanged. Runtime staysLiteRT-LM0.19.1CPU; generation uses deterministictemperature0 and source-isolatedsummary-v3 JSON/budget/word-boundary handling. Prior no-selection/size/hosting claims above describe historical stages and are superseded for current integration.

The new frozen same-language-v1 physical candidate and actualproduction-Hilt outputs pass individually reviewedEN/ES facts, contextual refusal and S1-S4source isolation. Old cross-language failures are retained as best-effort limitations; no translation or mixed-language guarantee is inferred. Final independent acceptance, downstream explicit Settings language/guidance, original language/grounding revalidation and final physical MVP gate remain separate.

Combined installed bytes2,771,963,893 (~2.77GB decimal). The6GBfree advisory covers normal partial-to-final rename plus worst-case simultaneous LLMpartial/tmp copy, embedding and64MiBmargin (~5.43GB). Runtime storage preflight remains remainingbytes+64MiB, not a new mandatory6GBthreshold. Existing old-model metadata safely fails pin matching; startup verification/setup can adopt a matching newfinal file by size/hash or expose re-download, without deleting personal notes or the historical model file.