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

`EmbedNoteUseCase` publishes `embeddingModelId` and `hnswIndexVersion` after storing current vectors, making `READY` reachable with both installed packs. Marker presence establishes usability rather than full library coverage: later retrieval must tolerate `CHUNKED` notes. Transform still needs only the language pack. The backlog is bounded at 50 per installation trigger; larger libraries need the planned reindex/recovery feature.

### Engine Warm-Up Is Still a Metadata Handshake

`InstalledPackEngineWarmup` checks installed rows against pins without loading a runtime. Summarize loads the LLM lazily; visible `Warm` does not prove that model initialization has completed. Keep the existing planned loader integration and visible failure/cancellation contract. Existing model reuse should not be removed just to force different output.

### Retrieval and Grounding

Home search is a separate title/body matcher and proves no Ask AI ranking quality. Hybrid retrieval now has a working HNSW nearest-neighbour read (`hnsw-semantic-retrieval`): 768-dimensional COSINE ANN with `min(limit * 4, 50)` bounded candidates, `modelId` filtering, `(distance, chunkId)` deterministic ordering, and `INDEXED`-only source mapping. The separate model-free lexical scorer computes bilingual BM25-lite. The fusion stage (`hybrid-ranking`) now normalizes lexical scores as `raw / maxRaw` over the fixed 20-candidate pool and semantic scores as `(1 - distance)` clamped to `0.0..1.0`, fuses them with literal `0.4`/`0.6` weights without renormalizing a missing modality, keeps scores `>= 0.4`, unions duplicate chunk ids, caps chunks at 3 per note, and fills 6 chunks by default (maximum 8) inside the 1,336 estimated-token budget. Ask AI wiring, prompt assembly and the insufficient-context response remain (`ask-ai-grounded-answer`). The small bilingual fixture set must cover names/dates and insufficient context. If no source is usable, return the existing insufficient-information response without calling the LLM. A SQLite FTS5 sidecar remains a later fallback, not a new MVP dependency. Residual risks: the weights and the `0.4` floor are starting values from discovery, not an evaluated sweep; relative lexical normalization makes the strongest lexical hit `1.0`, so a query sharing one rare token with one note can pass on lexical-only evidence; semantic-only evidence is strict (about `0.667` similarity is needed), so paraphrase matches can under-fill the context; `CHUNKED` notes without vectors can appear only as the strongest lexical match; the budget can legitimately return fewer than 5 chunks; sequential semantic-then-lexical reads add latency and are not atomic, so a concurrent edit can make the two pools' metadata differ (the later lexical read wins); ANN recall on tiny libraries is expected but must be reported, not loosened; post-filtering can return fewer than `limit` hits when the candidate budget is consumed; combining the HNSW condition with `modelId` is supported in ObjectBox 5.4.2 but the Kotlin-side filter remains a guard; no caching or persistence of results. Real bilingual quality is still unproven: the opt-in emulator gate shows the agreed EN/ES sources and supporting facts, while final airplane-mode acceptance remains on the physical phone.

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
- Model hosting and exact pins are settled in `model-packs-v1`; the required notice, terms, and explicit download acceptance are in place. No remote manifest or update check is introduced.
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

### Ask UI Is Not Yet Production Answering

The Ask single-exchange UI and lifecycle are implemented behind a cancellable domain stream.
Until `ask-ai-grounded-answer`, a ready production submission reports answering unavailable; no
demonstration answer, ungrounded model call or invented source is substituted. Source mapping,
disclosure, saving and physical bilingual grounded-quality acceptance remain pending. Automated
UI evidence uses an explicit non-exported debug host and does not prove real-model quality.
