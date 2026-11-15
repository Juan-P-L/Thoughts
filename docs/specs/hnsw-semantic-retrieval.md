# Feature Implementation Spec: Search chunks with ObjectBox HNSW

## Source Feature

- `id`: `hnsw-semantic-retrieval`
- `area`: `retrieval`
- `depends_on`: `embedding-pipeline` (accepted, merged)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

- `feature-spec`, `feature-implementer`, `feature-validator` — plan, implement and independently validate this contract.
- `testing-setup` — deterministic JVM fixtures, real-ObjectBox JVM suites (no emulator), the opt-in real-model instrumented gate, and the existing screenshot/connected/lint matrix.
- `litert-runtime` — evaluated and **not applicable**: this slice adds no native runtime, no `.tflite` graph and no LiteRT `CompiledModel`; the accepted `MediaPipeTextEmbedder` is reused unchanged.
- No skill exists for ObjectBox HNSW/ANN querying or on-device vector retrieval. This spec is the authoritative local contract for the `nearestNeighbors`/`findWithScores` usage and its bounded-candidate policy.

## Goal

Make the persisted vector index usable for Ask AI. A question string is embedded with the existing `TextEmbedder` in `QUERY` format, ObjectBox's 768-dimension `COSINE` HNSW index returns the nearest stored chunk embeddings with their distances, and each hit is mapped back to a live, currently indexed chunk and its note title. The result is a bounded, deterministic, domain-level retrieval primitive for the later `hybrid-ranking` slice; no ranking fusion, thresholds, source UI or Ask screen is added here.

## Non-Goals

- Lexical/BM25 scoring, score normalization, 0.4/0.6 weighting, relevance thresholds, deduplication by note, per-note chunk caps, and 5-8-chunk context assembly (`lexical-scorer`, `hybrid-ranking`).
- Ask AI UI, question validation, job/AI-result/provenance writes, citation surfaces, or saving an answer.
- Reindex, recovery sweep, index-state changes, manifest writes, or any change to `EmbedNoteUseCase`/`IndexNoteUseCase`.
- Model download, model pins, embedder adapter changes, prompt changes, new dependencies, or UI/strings/screenshots.
- ObjectBox schema changes or HNSW parameter changes: `EmbeddingEntity.vector` already declares `@HnswIndex(dimensions = 768, distanceType = COSINE)`; `neighborsPerNode`/`indexingSearchCount` stay at their defaults.
- Exhaustive recall/latency studies, HNSW parameter sweeps, or 1k/5k/10k scale benchmarks. Timings are contextual only.

## Job Story

When my library is indexed and I ask a question,
I want the app to find the stored chunk vectors that are closest in meaning to my question, together with the note each chunk came from,
so that a later grounded Ask AI answer can be built from real note content instead of the whole library.

## Users And Permissions

- Local device user: retrieval reads only local vectors, chunks and notes. No account, permission, network or model download is involved; a missing embedding capability fails safely without touching notes.
- Implementer/validator: default JVM and instrumented suites must stay offline and model-free (fake vectors only). The single opt-in device test may load the already-provisioned pinned `embedding_gemma.task`; it never downloads.

## Acceptance Scenarios

### Scenario 1: Nearest neighbors agree with brute-force cosine

Given a temporary store with a small deterministic fixture (≤ 24 chunk embeddings, seeded pseudo-random 768-float vectors, one of them exactly equal to a query vector)
When the production nearest-neighbor query runs for several query vectors with `k = 5`, and the expected ranking is computed by brute-force cosine over the vectors **read back from the store**
Then the returned chunk ids equal the brute-force top-k by descending similarity, scores are non-decreasing (nearest first), the identical vector ranks first with an approximately zero distance, and repeated identical queries return the same order.

### Scenario 2: Expected bilingual sources are retrieved

Given the agreed small Spanish/English fixture notes are embedded on device with the real pinned EmbeddingGemma task, and the runner argument `thoughtsRealRetrieval=1` is set
When the user's Spanish question and its English counterpart are searched
Then the expected note and chunk are returned within the requested top-k for each language, and the test logs the observed per-query timing, the candidate budget, the hit count and the model version without logging note text.

### Scenario 3: Candidates are bounded

Given a result limit `limit` and a store with more embeddings than the budget
When a search runs
Then storage is asked for exactly `min(limit * 4, 50)` neighbours, at most `limit` hits are returned, `candidateLimitReached` is true when the budget was fully consumed, and no code path scans or scores every embedding.

### Scenario 4: Empty index

Given no `EmbeddingEntity` rows (or none for the current model family)
When a search runs
Then the result has zero hits and zero examined candidates, no exception is thrown, and the embedder is still called exactly once.

### Scenario 5: Dimension mismatch is rejected, never crashed

Given a query vector that is not 768 floats, or contains a non-finite value
When the storage query is invoked directly
Then it throws `IllegalArgumentException` before reaching ObjectBox and the store stays usable; when the embedder returns such a vector through `SemanticRetriever`, the search fails with `EmbeddingUnavailableException` and no storage query is issued.

### Scenario 6: Deleted or superseded chunks are not returned

Given embeddings whose chunk row was deleted or replaced, whose note is soft-deleted, whose note is no longer `INDEXED` (stale body/superseded index), or whose chunk row is missing entirely
When a search runs
Then those candidates are dropped, only live `INDEXED` notes are returned, and the surviving hits still map to the correct `noteId`, current note title, chunk `ordinal`, `text` and `startOffset..endOffset`.

### Scenario 7: Query embedding contract

Given a question string
When `SemanticRetriever.search` runs
Then the embedder receives exactly one `EmbeddingInput(role = QUERY, title = null, text = question)`, an `EmbeddingUnavailableException` from the embedder propagates unchanged, and `CancellationException` is rethrown rather than converted.

### Scenario 8: Scope stays retrieval-only

Given the finished slice
When the diff is inspected
Then `app/objectbox-models/default.json` is byte-identical, no UI/string/navigation/screenshot reference changed, no dependency or permission was added, `feature/` imports no `ai/`/`data/` type, and no note, chunk, embedding or manifest write path was modified.

## Repository Research

### Files Inspected

- `feature_list.json` — selected entry, its three verification clauses, and the "no exhaustive benchmark" note.
- `AGENTS.md`, `PROGRESS.md` — harness workflow, `accepted`-dependency rule, Gradle gateway, evidence/freshness expectations.
- `ARCHITECTURE.md` — package boundaries, ObjectBox schema policy, HNSW annotation, readiness and embedding-pipeline as-built sections.
- `docs/technical-discovery.md` — hybrid retrieval plan, HNSW configuration guidance, deferred benchmark scope, as-built embedding notes.
- `docs/domain-model.md`, `CONTEXT.md` — `Chunk`, `Embedding`, `Retrieval`, `Hybrid Retrieval`, `Index State`, `Citation/Source` vocabulary.
- `docs/risks-and-open-questions.md` — "Retrieval and Grounding": hybrid still needs HNSW + source mapping; no FTS5 sidecar.
- `docs/specs/embedding-pipeline.md` — spec structure, the `CHUNKED`/`INDEXED` writer rules, opt-in real-model gate pattern, and model-free default-suite rule.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/EmbeddingEntity.kt` — `@HnswIndex(dimensions = 768, distanceType = COSINE)` on nullable `FloatArray vector`; existing "querying it is a later feature" KDoc.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/mapper/EmbeddingMapper.kt` — rejects null/wrong-size/non-finite vectors before ObjectBox, so every persisted row is 768 floats.
- `app/src/main/kotlin/com/thoughts/app/domain/model/{Embedding,Chunk,Note,IndexManifest}.kt` — vector model, chunk fields, `IndexState`, manifest markers.
- `app/src/main/kotlin/com/thoughts/app/domain/embedding/TextEmbedder.kt` — `EmbeddingRole.QUERY`, `EmbeddingInput`, `EMBEDDING_MODEL_ID`, `EMBEDDING_DIMENSIONS`, `EmbeddingUnavailableException`.
- `app/src/main/kotlin/com/thoughts/app/ai/embedding/MediaPipeTextEmbedder.kt` — already maps `QUERY` to `RETRIEVAL_QUERY` without a title and validates 768 finite floats; unchanged by this slice.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/{EmbeddingRepository,ChunkRepository,NoteRepository}.kt` and `app/src/main/kotlin/com/thoughts/app/data/repository/*Impl.kt` — `ObjectBoxRepository.read{}`/`transaction{}`, `oneOf(LongArray)` usage, revision-counter style, `get`/`getForNote` surfaces.
- `app/src/main/kotlin/com/thoughts/app/ai/indexing/EmbedNoteUseCase.kt` — the only vector writer: stable `modelId = EMBEDDING_MODEL_ID`, `dimensions = 768`, `INDEXED` only after vectors + manifest markers.
- `app/src/main/kotlin/com/thoughts/app/ai/di/{EmbeddingModule,RepositoryModule}.kt`, `feature/ai/AiEntryPoint.kt` — Hilt composition and the domain-only test seam.
- `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt` — `MyObjectBox` in a temp directory, `reopenStore()`, `note()`/`chunk()`/`embedding()` builders, `Dispatchers.Unconfined`.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/{FakeEmbeddingRepository,FakeChunkRepository}.kt`, `app/src/test/kotlin/com/thoughts/app/feature/notes/FakeNoteRepository.kt` — the three in-repo fakes that must compile against new interface methods.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/{RealEmbeddingDeviceTest,AiTestEntryPoint}.kt` — runner-argument gate, manual provisioning, `clearLibrary()`/`clearAiSetup()` cleanup, production entry point reuse.
- `app/build.gradle.kts`, `gradle/libs.versions.toml` — ObjectBox `5.4.2` (`objectbox-android`), WorkManager and MediaPipe pins; no new dependency is required.

### Existing Patterns To Follow

- Domain stays runtime-free; `feature/` sees only domain types through `AiEntryPoint`; ObjectBox types appear only under `data/`.
- Repositories run on the injected `@IoDispatcher` through `ObjectBoxRepository.read{}` and never block the main thread.
- Use cases/adapters live under `ai/`, are `@Singleton`, and are injected through a small Hilt module; identity values come from the compiled pins, not hardcoded duplicates of model versions.
- Default JVM suites use fakes or a temporary real ObjectBox store; no socket and no native model. Only an opt-in instrumented test may load the pinned artifact.
- Verification runs through `bash scripts/gw.sh <tasks>` with redirected logs, an explicit timeout, serialized device checks, and the schema/whitespace guards.

### Current Gaps

- No `nearestNeighbors` call exists anywhere; `EmbeddingRepository` only does CRUD.
- No way to read chunks or notes by id set, so candidate-to-source mapping has no efficient path.
- No retrieval port, implementation, Hilt binding, entry-point exposure or tests.
- ObjectBox HNSW query semantics (score ordering, condition combination, wrong-dimension behavior) are unproven in this repository.

## Ambiguities Resolved

- **Which notes count as retrievable?** Only active notes whose `indexState == INDEXED`. A `STALE`/`INDEXING`/`CHUNKED`/`FAILED` note means its stored chunks may no longer match the body, so returning them would ground an answer in superseded text. This uses the existing state machine instead of inventing a new flag.
- **Does retrieval read `IndexManifest`?** No. Ask readiness already gates on `embeddingModelId`/`hnswIndexVersion`; duplicating that check would couple retrieval to a second source of truth. An empty index is a normal empty result.
- **Distance or similarity?** The port exposes ObjectBox's raw cosine **distance** (`Double`, lower = closer) and never converts it. Normalization and thresholds belong to `hybrid-ranking`; tests assert ordering agreement with brute-force cosine rather than assuming `1 - cos`.
- **Model filtering.** Rows are queried with `modelId == EMBEDDING_MODEL_ID` and filtered again in Kotlin, so a stale vector family can never be returned even if `deleteForModel` was skipped.
- **Layer naming.** `SemanticRetriever` is a domain port (like `SelectionSummaryGenerator`); `EmbeddingSemanticRetriever` is the `ai/` implementation. A future Ask ViewModel can depend on the port without importing `ai/`.

## Technical Approach

1. **Domain port and models** — `domain/retrieval/SemanticRetrieval.kt`:
   - `interface SemanticRetriever { suspend fun search(question: String, limit: Int = DEFAULT_RESULT_LIMIT): SemanticSearchResult }`.
   - `data class RetrievedChunk(chunkId, noteId, noteTitle, ordinal, text, startOffset, endOffset, distance)`.
   - `data class SemanticSearchResult(hits: List<RetrievedChunk>, examinedCandidates: Int, candidateLimitReached: Boolean)`.
   - `data class EmbeddingNeighbor(embeddingId: Long, chunkId: Long, modelId: String, distance: Double)`.
   - Constants: `DEFAULT_RESULT_LIMIT = 8`, `MAX_RESULT_LIMIT = 20`, `CANDIDATE_FACTOR = 4`, `MAX_CANDIDATES = 50`, and `fun candidateBudget(limit) = (limit * CANDIDATE_FACTOR).coerceAtMost(MAX_CANDIDATES)`.
2. **Storage query** — extend `EmbeddingRepository` with `suspend fun nearestNeighbors(queryVector: FloatArray, maxResults: Int): List<EmbeddingNeighbor>`; implement in `EmbeddingRepositoryImpl` inside `read { }`: validate `maxResults > 0`, `queryVector.size == EMBEDDING_DIMENSIONS`, all finite (throw `IllegalArgumentException` before ObjectBox), then `embeddings.query(EmbeddingEntity_.vector.nearestNeighbors(queryVector, maxResults).and(EmbeddingEntity_.modelId.equal(EMBEDDING_MODEL_ID)))`, `use { it.findWithScores() }`, map to `EmbeddingNeighbor` using `result.get()`/`result.score`, and sort by `(distance, chunkId)` for determinism. Verify the exact Kotlin signatures (`nearestNeighbors`, `findWithScores`, `ObjectWithScore`) against the resolved ObjectBox `5.4.2` artifact. If the combined `modelId` condition does not compile or behaves as an unsupported combination, issue the plain nearest-neighbor query and filter `modelId` in Kotlin; record the deviation in the spec as-built notes.
3. **Id-set reads** — add `suspend fun getByIds(ids: List<Long>): List<Chunk>` to `ChunkRepository` and `suspend fun getByIds(ids: List<Long>): List<Note>` to `NoteRepository`, implemented with a single `oneOf(LongArray)` query (empty input ⇒ empty list, no query). Update `FakeChunkRepository`/`FakeNoteRepository`; no other implementation exists.
4. **Retriever** — `ai/retrieval/EmbeddingSemanticRetriever` (`@Singleton`, constructor: `TextEmbedder`, `EmbeddingRepository`, `ChunkRepository`, `NoteRepository`):
   - `require(limit in 1..MAX_RESULT_LIMIT)`; compute `budget = candidateBudget(limit)`.
   - `vector = textEmbedder.embed(EmbeddingInput(role = QUERY, title = null, text = question))`; require 768 finite values or throw `EmbeddingUnavailableException` (defense in depth; the adapter already does this).
   - `neighbors = embeddingRepository.nearestNeighbors(vector, budget)`.
   - Load `chunks = chunkRepository.getByIds(neighbor chunkIds)` and `notes = noteRepository.getByIds(chunk noteIds)` in that order (one query each), build id maps.
   - Keep a neighbor only when its chunk exists, its note exists, `note.deletedAt == null`, and `note.indexState == IndexState.INDEXED`; drop duplicates by `chunkId`.
   - Sort by `(distance, chunkId)`, take `limit`, map to `RetrievedChunk` with the note's current title and the chunk's ordinal/text/offsets.
   - Return `SemanticSearchResult(hits, examinedCandidates = neighbors.size, candidateLimitReached = neighbors.size == budget)`.
   - Never catch `CancellationException`; do not log question text or chunk text (at most counts and elapsed milliseconds via the caller).
5. **Wiring** — `ai/di/RetrievalModule` binds `SemanticRetriever` to `EmbeddingSemanticRetriever`; add `fun semanticRetriever(): SemanticRetriever` to `AiEntryPoint` so the opt-in instrumented test uses the production graph. Update the `EmbeddingEntity` KDoc to describe querying instead of calling it future work.
6. **JVM verification** — a deterministic fixture (seeded LCG vectors, brute-force cosine helper) proves query correctness, budget arithmetic, filtering, ordering, dimension guards, empty index and delete visibility on a real temporary store; a fake-embedder suite proves the port contract.
7. **Opt-in real gate** — `RealSemanticRetrievalDeviceTest` assume-skips before touching files unless `thoughtsRealRetrieval=1` and the pinned `embedding_gemma.task` is provisioned; it seeds the agreed EN/ES fixture notes, embeds them through the production `EmbedNoteUseCase`, and asserts the expected note/chunk is retrieved for one Spanish and one English question. Cleanup mirrors `RealEmbeddingDeviceTest`.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/retrieval/SemanticRetrieval.kt` — create; port, result/neighbor models, budget constants.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/EmbeddingRepository.kt` — modify; add `nearestNeighbors` and its KDoc (replace "querying is a later feature").
- `app/src/main/kotlin/com/thoughts/app/domain/repository/{ChunkRepository,NoteRepository}.kt` — modify; add `getByIds`.
- `app/src/main/kotlin/com/thoughts/app/data/repository/EmbeddingRepositoryImpl.kt` — modify; HNSW query, validation, model condition, deterministic ordering.
- `app/src/main/kotlin/com/thoughts/app/data/repository/{ChunkRepositoryImpl,NoteRepositoryImpl}.kt` — modify; `oneOf` id-set reads.
- `app/src/main/kotlin/com/thoughts/app/ai/retrieval/EmbeddingSemanticRetriever.kt` — create; query embedding, mapping, filtering, bounding.
- `app/src/main/kotlin/com/thoughts/app/ai/di/RetrievalModule.kt` — create; Hilt binding.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` — modify; expose `SemanticRetriever`.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/EmbeddingEntity.kt` — modify only the KDoc; no annotation change.
- `app/src/test/kotlin/com/thoughts/app/ai/indexing/{FakeEmbeddingRepository,FakeChunkRepository}.kt`, `app/src/test/kotlin/com/thoughts/app/feature/notes/FakeNoteRepository.kt` — modify; implement the new methods.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/{RetrievalFixtures,SemanticRetrieverTest,SemanticRetrievalPersistenceTest}.kt` — create.
- `app/src/test/kotlin/com/thoughts/app/data/HnswEmbeddingQueryTest.kt` — create; real-store query contract.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/{RealSemanticRetrievalDeviceTest,RetrievalFixtures}.kt` — create; opt-in bilingual gate and its agreed fixture.
- `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/domain-model.md`, `docs/risks-and-open-questions.md` — update; see below.

## Visual Design Impact

- UI involved: no
- Design source: not applicable
- Screens or states affected: none. Ask AI keeps its current placeholder; no route, string or control changes.
- New design artifact required: no — run the existing screenshot suite to prove no reference drifted (expected 38/38 unchanged).

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — new `domain/retrieval` port and `ai/retrieval` adapter, the extended repository read surface, the HNSW query/candidate-budget/validity contract, and the `AiEntryPoint` addition.
- `CONSTRAINTS.md`: not needed — no new repo-wide MUST/MUST NOT beyond `ARCHITECTURE.md` and this spec.
- `AGENTS.md`: not needed — startup path, stack, commands and workflow are unchanged.
- `CONTEXT.md`: not needed — `Retrieval`, `Chunk` and `Index State` already define the vocabulary; the new result type is an implementation detail.
- `docs/domain-model.md`: update — retrieval result semantics (distance ordering, `INDEXED`-only sources, bounded candidates, no manifest read).
- `docs/technical-discovery.md`: update — as-built ObjectBox `nearestNeighbors`/`findWithScores` usage, raw-distance rule, candidate budget, filtering and deferred tuning/benchmarks.
- `docs/risks-and-open-questions.md`: update — replace the "HNSW querying is pending" wording with the residual risks (ANN recall, combined-condition behavior, budget under-fill).

## Implementation Plan

1. Add the domain port/models/constants and the repository method signatures; update the three fakes so the module compiles.
2. Implement the ObjectBox query and prove it on a real temporary store against brute-force cosine, including empty, dimension, delete and model-filter cases; confirm the exact 5.4.2 Kotlin API before writing assertions.
3. Implement `EmbeddingSemanticRetriever` and its fake-based suite (query contract, budget, filtering, ordering, errors, cancellation).
4. Add the real-store end-to-end mapping test with a fake embedder, then wire Hilt and `AiEntryPoint`.
5. Add the opt-in bilingual device test, provision the pinned task, run the full verification matrix.
6. Update durable docs and harness state; report any deviation (combined-condition fallback, ANN mismatch) instead of weakening an assertion.

## Implementation Tasks

- [ ] Create `domain/retrieval/SemanticRetrieval.kt` with the port, `RetrievedChunk`, `SemanticSearchResult`, `EmbeddingNeighbor`, limits and `candidateBudget`.
- [ ] Add `EmbeddingRepository.nearestNeighbors`, `ChunkRepository.getByIds`, `NoteRepository.getByIds` and update the three fakes.
- [ ] Implement the HNSW query with pre-query 768/finite validation, `modelId` filtering and `(distance, chunkId)` ordering.
- [ ] Write `HnswEmbeddingQueryTest` (deterministic fixture, brute-force top-k, identical-vector near-zero distance, repeatability, empty index, wrong dimension, delete visibility, foreign-model exclusion, store reopen).
- [ ] Implement `EmbeddingSemanticRetriever` (QUERY input, budget, id-set reads, `INDEXED`-only filtering, bounded hits, examined count).
- [ ] Write `SemanticRetrieverTest` (recorded embedding input, budget arithmetic, cap, filtering, tie-break order, invalid vector, embedder failure, cancellation).
- [ ] Write `SemanticRetrievalPersistenceTest` on a real store (mapping of title/ordinal/text/offsets, soft-deleted/STALE/missing-chunk/orphan drops, EN/ES plumbing).
- [ ] Add `RetrievalModule` and `AiEntryPoint.semanticRetriever()`; update the `EmbeddingEntity` KDoc.
- [ ] Write the opt-in `RealSemanticRetrievalDeviceTest` + agreed EN/ES fixture, provision `embedding_gemma.task`, and execute it (not skipped).
- [ ] Run the verification matrix, update durable docs and harness state, record evidence.

## Verification Plan

- `./init.sh` — expected `Baseline verification passed.` (non-blocking; never starts long-running processes).
- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` — `BUILD SUCCESSFUL`, 0 failures/0 errors, only pre-existing intentional skips; assert the new suites ran and that no socket/native model was touched.
- Opt-in real gate (provision first: `adb -s <serial> push <local>/embedding_gemma.task /sdcard/Android/data/com.thoughts.app/files/models/embedding_gemma.task`): `ANDROID_SERIAL=<device> bash scripts/gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.ai.RealSemanticRetrievalDeviceTest -Pandroid.testInstrumentationRunnerArguments.thoughtsRealRetrieval=1` — expected 1 executed test / 0 failures, both languages retrieving the expected source in top-k, and logged timings/model version. Remove the pushed file afterwards. This run **must execute** for this feature: fakes prove plumbing only, so an unprovisioned artifact or unavailable device is a blocker to report, not a satisfied clause.
- `ANDROID_SERIAL=<device> bash scripts/gw.sh :app:connectedDebugAndroidTest` — expected 0 failures; existing suites unchanged, `RealSemanticRetrievalDeviceTest` and the other opt-in tests self-skipping.
- `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` — expected 38/38 with `diffPercent 0.0` and no reference change.
- `bash scripts/gw.sh :app:lintDebug` — expected 0 errors (pre-existing warnings only).
- `git diff --exit-code -- app/objectbox-models/default.json` — expected exit 0 (no schema change).
- `git diff --check` — expected clean.
- Scope guards: `rg "import com\.thoughts\.app\.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature` (no matches), `rg "nearestNeighbors" app/src/main` (only the repository and the retriever), and `git status` showing no manifest, dependency, permission, backup, string, screenshot or `init.sh` change.
- No new E2E harness: the repo has none, and retrieval has no observable user flow until Ask AI ships. JVM real-store suites plus the opt-in device gate are the appropriate coverage; `./init.sh` remains the non-blocking baseline and devices are serialized per `AGENTS.md`.

## Evidence To Capture

- `./init.sh` tail and exit code.
- Unit suite totals plus the new suite names/test counts and the raw `app/build/test-results/testDebugUnitTest/TEST-*.xml` paths.
- Brute-force vs HNSW comparison output (fixture size, k, query count) and the observed ordering result.
- Connected suite totals, device/API/serial and the raw XML path; the opt-in run's 1-test result with per-language expected-source assertions and logged timings, or an explicit "UNRUN" plus a blocker report.
- Screenshot comparison counts with `diffPercent`, lint result, schema guard and `git diff --check` exit codes.
- Source working-tree fingerprint plus the changed-file list (algorithm as used by recent specs), so freshness is verifiable.

## Validator Checklist

- [ ] Implementation stays inside retrieval scope: no hybrid scoring, threshold, dedup, Ask UI, lexical metadata, reindex, manifest write or embedding-model change.
- [ ] Scenarios 1–8 pass, or an unrun scenario is declared with a reason and remains a blocker for acceptance.
- [ ] HNSW query returns exactly 768-dimensional COSINE results, candidates are bounded at `min(limit*4, 50)`, and no exhaustive scan/benchmark was added.
- [ ] Deleted, superseded (`indexState != INDEXED`), orphan and foreign-model candidates are provably excluded, and hits map to the correct note/chunk fields.
- [ ] Dimension mismatch is rejected before ObjectBox with a typed/`IllegalArgumentException` failure and no crash.
- [ ] Default suites are offline and model-free; only the opted-in device test loads the pinned task.
- [ ] `default.json`, dependencies, permissions, UI, strings and navigation are unchanged.
- [ ] Verification evidence is fresh, reproducible and recorded; `feature_list.json` and `PROGRESS.md` were updated correctly.
- [ ] Durable docs describe the as-built retrieval contract (distance semantics, budget, `INDEXED`-only sources, deferred tuning).

## Risks and Open Questions

- **ObjectBox 5.4.2 API shape (highest risk).** `nearestNeighbors`/`findWithScores`/`ObjectWithScore` names and the ability to combine an HNSW condition with a `modelId` condition must be confirmed against the resolved artifact. The documented Java/Kotlin examples support both; if the combined condition fails, fall back to a Kotlin `modelId` filter and record it. Never drop the 768/finite guard.
- **ANN recall on the fixture.** With ≤ 24 vectors and default `neighborsPerNode = 30`, exact agreement with brute force is expected. A mismatch means a real configuration or usage problem: report it, do not relax the assertion or add a tolerance without evidence.
- **Filtering reduces the candidate yield.** Post-filtering `INDEXED`-only notes can return fewer than `limit` hits when the budget is consumed; `candidateLimitReached` makes that explicit, and `hybrid-ranking` may later retry with a larger budget. No unbounded retry loop is added here.
- **Stale-index windows.** Excluding `STALE`/`INDEXING` notes keeps answers grounded but temporarily hides a note being re-embedded; correctness wins over availability, and the existing pipeline restores it.
- **Bilingual quality is only partially in this slice.** The JVM suites prove plumbing, filtering and mapping with fake vectors; the agreed Spanish/English semantic expectation is proven solely by the opt-in real-model gate and, ultimately, the physical offline MVP acceptance. Emulator timings are contextual, not gates.
- **No persistence of retrieval results.** Nothing is cached or stored, so repeated questions repeat the embedding and query; caching is deferred with the Ask AI work.
