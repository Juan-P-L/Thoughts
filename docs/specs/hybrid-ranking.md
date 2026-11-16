# Feature Implementation Spec: Combine lexical and semantic ranking

## Source Feature

- `id`: `hybrid-ranking`; `area`: `retrieval`; `source`: `feature_list.json`.
- `depends_on`: `hnsw-semantic-retrieval`, `lexical-scorer` (both `accepted` and merged).
- Planning status: `not_started`; planner-only run on `2026-11-16`.
- Base: `2bbec226540059bfc81a92aa1b3db54fcdb811f7`; branch `feature/hybrid-ranking`.
- Planning itself does not implement, self-verify, or independently accept the feature.

## Relevant Skills

- `.agents/skills/feature-spec/SKILL.md` — planning contract used to produce this spec.
- `.agents/skills/feature-implementer/SKILL.md` — the implementer must load it; one-feature scope, self-verification, never `accepted`.
- `.agents/skills/feature-validator/SKILL.md` — the validator must load it; independent accept/revise/block.
- `.agents/skills/testing-setup/SKILL.md` — selected: deterministic JVM fakes, real-ObjectBox local suites, the opt-in real-model device gate, and the existing Gradle command matrix. No new test library or harness is required.
- Evaluated and not selected: `litert-runtime` (no new native graph or `CompiledModel`; the accepted MediaPipe embedder is reused behind `TextEmbedder`) and `android-permissions-security` (no permission, network, storage, export, or backup change).

## Goal

Turn the two accepted retrieval primitives into one ranked, bounded context result for Ask AI. A question is sent to the semantic retriever and the lexical retriever, both raw score sets are normalized, weighted `0.4` lexical / `0.6` semantic, filtered by a relevance threshold, deduplicated by note, and bounded to the 5-8 chunk / 2k-context window. No Ask UI, prompt, generation, persistence, schema, or dependency change is part of this slice.

## Non-Goals

- Ask AI screen, question input, prompt templates, generation, streaming, answer text, source UI, saving an answer, or `AiJob`/`AiResult`/`AiSource` writes.
- New retrieval algorithms, HNSW tuning, lexical scoring/tokenization changes, FTS5, corpus prefilter, caching, stored retrieval results, background work, or reindex.
- Changing `SemanticRetriever`, `LexicalRetriever`, `EmbeddingSemanticRetriever`, `ChunkLexicalRetriever`, `Bm25LexicalScorer`, or their tests beyond additive test fixtures.
- ObjectBox entities/schema, dependencies, permissions, manifest, backup policy, strings, navigation, screenshots, or `init.sh`.
- Exhaustive lexical-only/semantic-only/hybrid recall or latency comparisons, parameter sweeps, or a physical-device quality benchmark.

## Job Story

When I ask a question across my indexed notes,
I want exact names, dates, and terms to count alongside meaning-based similarity, with near-duplicate note chunks collapsed and the context kept inside the model window,
so that a later grounded Ask AI answer uses a small, relevant, source-identified set of chunks instead of an arbitrary one.

## Users And Permissions

- Local device user: one person, no accounts, roles, network, or new permissions. Retrieval reads local notes, chunks, and vectors only.
- Implementer/validator: default JVM suites stay offline and model-free (fakes and a real temporary ObjectBox store). Only the opt-in instrumented test may load the already-provisioned pinned EmbeddingGemma task; it never downloads.
- No note, chunk, embedding, job, result, or manifest content is written by the fusion layer. Question, title, and chunk text are never logged.

## Acceptance Scenarios

### Scenario 1: Weighted normalized fusion

Given lexical hits with positive raw scores and semantic hits with finite cosine distances
When fusion ranks them
Then each lexical score is divided by the largest raw lexical score in the 20-candidate pool, each semantic score is `(1 - distance)` clamped to `0.0..1.0`, and each fused score is exactly `0.4 * lexical + 0.6 * semantic` for a chunk present in both pools (verified against hand-calculated values).

### Scenario 2: Missing modality is explicit

Given a chunk found by only one retriever
When fusion scores it
Then the absent modality contributes `0.0` (weights are not renormalized), a lexical-only chunk reports `lexicalScore` with `semanticSimilarity = null`, and a semantic-only chunk reports `semanticSimilarity` with `lexicalScore = null`; both remain candidates for the threshold.

### Scenario 3: Relevance threshold

Given fused scores on both sides of the threshold
When the ranked list is filtered
Then a score `>= 0.4` is kept, a score `< 0.4` is dropped, non-finite scores are never returned, and no-context input (no candidates, or all candidates below the threshold) returns an empty result instead of a placeholder chunk.

### Scenario 4: Note deduplication and chunk union

Given several chunks from the same note and the same chunk id in both pools
When the result is assembled
Then a repeated chunk id produces one entry (best lexical score and closest distance, metadata from the lexical hit), at most 3 chunks per note are returned, and the remaining chunks come from other notes by fused rank.

### Scenario 5: Bounded context candidates

Given more passing candidates than the requested limit or the estimated-token budget allows
When the result is assembled
Then the default is 6 chunks, the maximum accepted limit is 8, never more than 8 are returned, chunks are added in fused rank until the estimated budget of 1,336 tokens is reached, an oversized chunk is skipped without truncation, and each retained chunk costs 16 overhead tokens plus title and text at `ceil(chars / 4)`.

### Scenario 6: Deterministic ties and cancellation/error behavior

Given equal fused scores, or a retriever that fails or is cancelled
When a search runs
Then ties break by higher semantic similarity, then higher lexical score, then ascending `chunkId`; `CancellationException` and retriever failures propagate unchanged with no partial result; and no second retrieval attempt happens even when the semantic candidate budget was exhausted.

### Scenario 7: Bilingual fixture retrieves the expected source

Given the agreed six-note Spanish/English fixture is chunked and embedded with the pinned model, and the opt-in argument is set
When the agreed English and Spanish questions run through the production hybrid retriever
Then each question returns its own note's chunk within the top 3, the returned chunk text contains the expected fact for that question, the note cap holds, and only counts, ranks, timings, and the model version are logged.

### Scenario 8: Scope stays ranking-only

Given the finished slice
When the diff is inspected
Then `app/objectbox-models/default.json`, dependencies, permissions, manifest, backup rules, strings, navigation, UI, screenshots, and `init.sh` are unchanged; no `feature/` code imports `ai/` or `data/`; and no Ask screen, prompt, generation, job, cache, or persistence path was added.

## Repository Research

### Files Inspected

- `feature_list.json` — `hybrid-ranking` scope, three verification clauses, the 0.4/0.6 and 5-8-chunk note, and the deferred comparison rule.
- `AGENTS.md`, `PROGRESS.md` — accepted-dependency rule, Gradle gateway, evidence/freshness expectations, current next step.
- `ARCHITECTURE.md` — package boundaries; Semantic Retrieval and Lexical Retrieval sections; the still-pending fusion sentence in Persistence Layer.
- `docs/technical-discovery.md` — Hybrid Retrieval steps 1-5, context budget, HNSW configuration, deferred comparisons.
- `docs/domain-model.md`, `CONTEXT.md` — `Chunk`, `Retrieval`, `Hybrid Retrieval`, `Index State`, `Citation / Source`, and the semantic/lexical result semantics.
- `docs/build-brief.md`, `docs/risks-and-open-questions.md` — grounded Ask scope, insufficient-context rule, agreed bilingual fixture, retrieval risks.
- `docs/specs/hnsw-semantic-retrieval.md`, `docs/specs/lexical-scorer.md`, `docs/specs/embedding-pipeline.md` — accepted contracts, opt-in gate pattern, model-free test rule.
- `app/src/main/kotlin/com/thoughts/app/domain/retrieval/SemanticRetrieval.kt` — `RetrievedChunk` (raw distance), `SemanticSearchResult`, limits, `candidateBudget`.
- `app/src/main/kotlin/com/thoughts/app/domain/retrieval/LexicalRetrieval.kt` — `LexicallyScoredChunk` (raw positive score), `LexicalSearchResult`, version.
- `app/src/main/kotlin/com/thoughts/app/ai/retrieval/EmbeddingSemanticRetriever.kt` — query embedding, bounded neighbours, `INDEXED` filtering, cancellation behavior.
- `app/src/main/kotlin/com/thoughts/app/ai/retrieval/{ChunkLexicalRetriever,Bm25LexicalScorer,LexicalTokenizer}.kt` — orchestration, corpus scan, scoring, normalization/stopwords.
- `app/src/main/kotlin/com/thoughts/app/ai/di/RetrievalModule.kt`, `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` — composition and the domain-only entry point.
- `app/src/main/kotlin/com/thoughts/app/ai/prompting/SummaryPrompt.kt` — the 2,048 / 512 / 200 / 1,336 budget arithmetic and `ceil(chars / 4)` estimator mirrored here.
- `app/src/main/kotlin/com/thoughts/app/ui/askai/AskAiScreen.kt` — the unchanged placeholder; Ask still has no question input.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/{RetrievalFixtures,LexicalFixtures}.kt`, `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt`, `app/src/test/kotlin/com/thoughts/app/ai/indexing/FakeTextEmbedder.kt` — reusable vector/hash helpers, real-store builders, and the fake embedder.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/{RetrievalFixtures,RealSemanticRetrievalDeviceTest}.kt` — the agreed six-note EN/ES fixture and the opt-in runner-argument gate to reuse.

### Existing Patterns To Follow

- Domain ports and result models live in `domain/retrieval`; implementations and pure calculation live in `ai/retrieval`; `feature/` sees domain types only through `AiEntryPoint`.
- Retrievers are `@Singleton`, validate limits before delegation, never catch `CancellationException`, never log content, and never cache or persist results.
- Default JVM tests use fakes or a real temporary ObjectBox store; only opt-in instrumented tests may load the pinned model.
- Gradle runs through `bash scripts/gw.sh` with redirected output, an explicit timeout, and the schema/whitespace guards.

### Current Gaps

- Nothing consumes `SemanticSearchResult` and `LexicalSearchResult` together; no fusion, normalization, threshold, note cap, context budget, or domain result type exists.
- `AiEntryPoint` exposes both retrievers but no combined port; no hybrid test or opt-in gate exists.
- The shared androidTest fixture records an expected title but not the expected supporting fact.

## Ambiguities Resolved

- **How are the two scales made comparable?** The semantic distance becomes an absolute similarity `(1 - distance).coerceIn(0, 1)`. The unbounded BM25-lite score becomes a pool-relative value `raw / maxRaw` over the fixed top-20 lexical pool. Max (not min-max) normalization keeps the relative strength of near-top hits instead of forcing the weakest hit to `0`.
- **What happens when a chunk appears in only one pool?** The missing component is `0.0`; weights are not renormalized. A lexical-only chunk therefore tops out at `0.4` and clears the threshold only as the strongest lexical match. This avoids the inversion where merely being present in the semantic pool with zero similarity would score worse than being absent.
- **How strict is the threshold?** `0.4` inclusive. It is the starting value for the agreed fixture, not a benchmark result: semantic-only evidence needs `0.667` similarity, and lexical-only evidence needs a normalized score of `1.0`.
- **What does "deduplicate by note" mean?** One entry per chunk, and at most 3 chunks from one note in the returned context. Distinct notes are not collapsed to one chunk, matching the discovery rule "at most 3 chunks per note".
- **How is the 2k budget applied?** Use the existing conservative `ceil(chars / 4)` estimate and reserve the same 512 output + 200 prompt tokens as the accepted summary budget: `2,048 - 512 - 200 = 1,336` estimated context tokens. The count is a ceiling; the budget can return fewer than 5 chunks for long chunks.
- **Which retriever runs first?** Semantic, then lexical, sequentially. A missing embedder fails fast before the full-corpus lexical scan, and one heavy operation runs at a time on the device. Results are fused from the two completed pools only.
- **Can the Ask path degrade to lexical when the embedder is unavailable?** Not here. `EmbeddingUnavailableException` propagates; readiness already gates Ask, and silently degrading would hide setup failures.
- **Is anything cached or written?** No. Each call recomputes both pools. The only write remains the lexical retriever's existing on-demand manifest marker.

## Technical Approach

### Domain Contract

Create `domain/retrieval/HybridRetrieval.kt` (no Android, ObjectBox, Hilt, or `ai` imports):

```kotlin
data class HybridChunk(
  val chunkId: Long, val noteId: Long, val noteTitle: String,
  val ordinal: Int, val text: String, val startOffset: Int, val endOffset: Int,
  val score: Double,                 // fused, 0.0..1.0
  val lexicalScore: Double?,         // normalized 0.0..1.0, null when absent
  val semanticSimilarity: Double?,   // 1 - distance clamped 0.0..1.0, null when absent
)

data class HybridSearchResult(
  val hits: List<HybridChunk>,
  val lexicalCandidateCount: Int,    // raw lexical pool size
  val semanticCandidateCount: Int,   // raw semantic pool size
)

interface HybridRetriever {
  suspend fun search(question: String, limit: Int = DEFAULT_CONTEXT_CHUNKS): HybridSearchResult
}
```

Constants: `HYBRID_LEXICAL_WEIGHT = 0.4`, `HYBRID_SEMANTIC_WEIGHT = 0.6`, `MIN_HYBRID_SCORE = 0.4`, `DEFAULT_CONTEXT_CHUNKS = 6`, `MAX_CONTEXT_CHUNKS = 8`, `HYBRID_CANDIDATE_LIMIT = MAX_RESULT_LIMIT` (20), `MAX_CHUNKS_PER_NOTE = 3`, `CONTEXT_ESTIMATED_TOKEN_BUDGET = 1_336`, `CONTEXT_CHUNK_OVERHEAD_TOKENS = 16`.

Add the pure helper `estimatedContextTokens(title: String, text: String): Int` using `ceil(length / 4.0)`; it must mirror `SummaryPrompt`'s arithmetic, and a JVM test asserts `CONTEXT_ESTIMATED_TOKEN_BUDGET == SummaryPrompt.CONTEXT_TOKENS - SummaryPrompt.OUTPUT_RESERVE_TOKENS - SummaryPrompt.PROMPT_RESERVE_TOKENS`.

### Pure Fusion

Create `ai/retrieval/HybridScoreFusion.kt` as a pure object/class with no coroutines or storage:

1. Index lexical hits by `chunkId`, keeping the highest raw score for duplicates; drop non-positive, non-finite, or non-finite-max entries.
2. Index semantic hits by `chunkId`, keeping the smallest distance; drop non-finite distances.
3. Compute `maxRawLexical` once from the retained lexical values; `lexical = raw / maxRawLexical` (all lexical candidates become `1.0` when only one exists or all raws are equal).
4. Compute `semantic = (1.0 - distance).coerceIn(0.0, 1.0)`.
5. Fuse `0.4 * (lexical ?: 0.0) + 0.6 * (semantic ?: 0.0)`; drop non-finite and `< MIN_HYBRID_SCORE`.
6. Take source fields from the lexical hit when both exist (it is read after the semantic pass), otherwise from the semantic hit.
7. Sort by fused score descending, then semantic similarity descending (`null` as `0.0`), then lexical score descending (`null` as `0.0`), then `chunkId` ascending.
8. Walk the sorted list: cap at 3 chunks per `noteId`; skip a chunk whose `estimatedContextTokens(title, text)` would exceed the remaining budget; keep scanning so a later smaller chunk can still fit; stop at `limit`.

The fusion object returns only retained `HybridChunk`s; the retriever wraps them in counts.

### Retriever Orchestration

Create `ai/retrieval/WeightedHybridRetriever.kt` (`@Singleton`, constructor `LexicalRetriever`, `SemanticRetriever`):

1. `require(limit in 1..MAX_CONTEXT_CHUNKS)`; throw `IllegalArgumentException` before any retriever call.
2. `if (question.isBlank())` return `HybridSearchResult(emptyList(), 0, 0)` without calling either retriever.
3. `semantic = semanticRetriever.search(question, HYBRID_CANDIDATE_LIMIT)`.
4. `lexical = lexicalRetriever.search(question, HYBRID_CANDIDATE_LIMIT)`.
5. Fuse and return `HybridSearchResult(hits, lexical.hits.size, semantic.hits.size)`.
6. Do not catch cancellation or failures; do not retry when `candidateLimitReached`; do not cache; do not log; do not write.

### Composition

- `ai/di/RetrievalModule`: add `@Binds @Singleton fun bindHybridRetriever(impl: WeightedHybridRetriever): HybridRetriever`.
- `feature/ai/AiEntryPoint`: add `fun hybridRetriever(): HybridRetriever` (domain type only; no Ask screen uses it yet).
- Do not change `AskAiScreen`, navigation, strings, or any existing retriever.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/retrieval/HybridRetrieval.kt` — create; port, result types, constants, budget helper.
- `app/src/main/kotlin/com/thoughts/app/ai/retrieval/HybridScoreFusion.kt` — create; pure normalization, fusion, threshold, dedup, budget.
- `app/src/main/kotlin/com/thoughts/app/ai/retrieval/WeightedHybridRetriever.kt` — create; validation, delegation order, blank/error behavior.
- `app/src/main/kotlin/com/thoughts/app/ai/di/RetrievalModule.kt` — modify; bind the hybrid port.
- `app/src/main/kotlin/com/thoughts/app/feature/ai/AiEntryPoint.kt` — modify; expose `HybridRetriever`.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/HybridScoreFusionTest.kt` — create; hand-calculated normalization/weights/threshold/ties/dedup/budget tests.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/HybridRetrieverTest.kt` — create; fake-retriever orchestration, limits, blank query, errors, cancellation, no cache/retry.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/HybridRankingPersistenceTest.kt` — create; real temporary store with production retrievers, a fake embedder, and controlled vectors.
- `app/src/test/kotlin/com/thoughts/app/ai/retrieval/HybridFixtures.kt` — create only if the existing fixtures need hybrid builders/fakes.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/RealHybridRetrievalDeviceTest.kt` — create; opt-in bilingual gate.
- `app/src/androidTest/kotlin/com/thoughts/app/ai/RetrievalFixtures.kt` — modify additively; add the expected supporting fact per agreed question.
- `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/domain-model.md`, `docs/risks-and-open-questions.md` — update as described below.

## Visual Design Impact

- UI involved: no.
- Design source: not applicable.
- Screens or states affected: none. Ask AI keeps its placeholder; no route, string, control, or accessibility surface changes.
- New design artifact required: no. Run the existing screenshot suite only if the implementation unexpectedly touches UI or shared resources.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — add a Hybrid Ranking section (port/result types, normalization, weights, threshold, missing-modality rule, note cap, token budget, sequential order, no cache/log/write), and replace the "ranking fusion and thresholds remain future work" sentence.
- `CONSTRAINTS.md`: not needed — absent; this contract and `ARCHITECTURE.md` cover the rule.
- `AGENTS.md`: not needed — startup path, stack, commands, and workflow are unchanged.
- `CONTEXT.md`: not needed — `Hybrid Retrieval`, `Retrieval`, `Chunk`, and `Index State` already define the vocabulary.
- `docs/technical-discovery.md`: update the Hybrid Retrieval steps with the as-built normalization/threshold/dedup/budget and keep Ask prompts/answers as later work.
- `docs/domain-model.md`: add a Hybrid Ranking Stage describing the returned fields, threshold, note cap, missing-modality behavior, and empty-result rule.
- `docs/risks-and-open-questions.md`: update Retrieval and Grounding (fusion implemented; residual threshold/relative-normalization/under-fill risks) without inventing benchmark or physical-device evidence.
- `PROGRESS.md`, `feature_list.json`: planner evidence now; implementation and validator evidence later, preserving accepted history.

## Implementation Plan

1. Add the domain contract/constants/helper and the pure fusion calculation.
2. Prove normalization, weights, threshold, ties, chunk union, note cap, and token budget with hand-calculated unit tests.
3. Add orchestration, validate limits/blank/error/cancellation, and wire DI plus `AiEntryPoint`.
4. Add the real-store bilingual integration test with production retrievers and a fake embedder.
5. Extend the agreed androidTest fixture with expected facts and add the opt-in real-model hybrid gate; provision the pinned task and execute it.
6. Run the verification matrix, update durable docs and harness state, and record revision-specific evidence.

## Implementation Tasks

- [ ] Create `domain/retrieval/HybridRetrieval.kt` with `HybridChunk`, `HybridSearchResult`, `HybridRetriever`, all constants, and `estimatedContextTokens`.
- [ ] Implement `HybridScoreFusion` with max-normalized lexical scores, clamped `1 - distance` similarity, literal `0.4/0.6` weights, inclusive `0.4` threshold, deterministic tie-breaks, chunk union, 3-per-note cap, and the 1,336-token budget.
- [ ] Implement `WeightedHybridRetriever` with `1..8` limit validation, blank-query short circuit, semantic-then-lexical calls at 20 candidates, and unchanged error/cancellation propagation.
- [ ] Bind `HybridRetriever` in `RetrievalModule` and expose `hybridRetriever()` on `AiEntryPoint`.
- [ ] Write `HybridScoreFusionTest` with hand-computed fusion values, boundary threshold, clamping, non-finite drops, ties, note cap, oversized chunk, and empty pools.
- [ ] Write `HybridRetrieverTest` proving default 6 / max 8, 20-candidate requests, direct question pass-through, blank-query no-call, semantic-first order, propagated failures/cancellation, and no retry/cache.
- [ ] Write `HybridRankingPersistenceTest` on a real temporary store using the production retrievers, valid chunk hashes/offsets, controlled 768-float vectors, EN/ES expected sources, a `CHUNKED` lexical-only note, and no note/embedding writes.
- [ ] Add `expectedFact` to the agreed androidTest fixture additively and write `RealHybridRetrievalDeviceTest` with the `thoughtsRealRetrieval=1` gate, top-3 expected source, fact-in-context assertions, note cap, and content-free logging.
- [ ] Run `./init.sh`, the focused/full JVM suites, lint, the schema/whitespace guards, and the opt-in device gate; record raw evidence and the source fingerprint.
- [ ] Update the four durable docs, `PROGRESS.md`, and the `hybrid-ranking` feature record with implementation evidence (status `passing`, never `accepted`).

## Verification Plan

- `./init.sh` — expected `Baseline verification passed.`; never starts long-running processes.
- `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest > <log> 2>&1` — expected `BUILD SUCCESSFUL`, 0 failures/0 errors, only the pre-existing opt-in skip; assert the new suites ran. The task compiles the changed debug sources, so a separate `assembleDebug` is not required.
- Focused reruns: `--tests "com.thoughts.app.ai.retrieval.Hybrid*"` for the fusion/retriever/persistence suites.
- Opt-in real gate (mandatory; provision first): push the pinned `embedding_gemma.task` to the app-private `models/` directory, seed the fixture through the production `EmbedNoteUseCase`, then run `ANDROID_SERIAL=<device> bash scripts/gw.sh :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.thoughts.app.ai.RealHybridRetrievalDeviceTest -Pandroid.testInstrumentationRunnerArguments.thoughtsRealRetrieval=1`. Expected 1 executed test / 0 failures with both languages retrieving the expected source in the top 3 and the expected fact present; remove the pushed file afterwards. An unprovisioned artifact or unavailable device is a blocker to report, not a satisfied clause.
- `timeout 600 bash scripts/gw.sh :app:lintDebug` — expected 0 errors, pre-existing warnings only.
- `git diff --exit-code -- app/objectbox-models/default.json` and `git diff --check` — expected exit 0.
- Scope guards: `rg "import com\.thoughts\.app\.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature` (no matches); inspect `git status` for no manifest/dependency/permission/backup/string/navigation/UI/screenshot/`init.sh` change; confirm `SemanticRetrieval.kt`, `LexicalRetrieval.kt`, and both production retrievers are untouched.
- No new E2E harness: the repo has none, and Ask has no observable user flow until its screen ships. JVM real-store coverage plus the opt-in real-model gate are the appropriate verification for this backend slice. No screenshot or full connected-suite rerun is required unless shared UI/resources change.

## Evidence To Capture

- Base SHA/branch plus the canonical `app/src` source fingerprint before and after the final verification.
- `./init.sh` exit code and tail; JVM suite totals and the raw `app/build/test-results/testDebugUnitTest/TEST-*.xml` paths with new suite names/counts.
- The opt-in run's 1-test result, device/API/serial, per-language expected-source rank, fact assertion, and logged counts/timings/model version (no note or question text), or an explicit `UNRUN` with a blocker.
- Lint result, schema guard, `git diff --check`, and scope-guard commands/output.
- Docs and harness state updated, with planning checks clearly separated from executed implementation checks.

## Validator Checklist

- [ ] Implementation stays inside ranking/fusion scope: no Ask UI, prompt, generation, persistence, schema, dependency, or retriever rewrite.
- [ ] Scenarios 1-8 pass; normalization, weights (0.4/0.6), threshold, note dedup, and bounded candidates are covered by hand-checkable tests.
- [ ] Missing-modality, tie-break, blank-query, empty/no-context, cancellation, and error-propagation behavior match this spec.
- [ ] The returned context never exceeds 8 chunks, 3 per note, or 1,336 estimated tokens; the 20-candidate pools are used for both retrievers.
- [ ] The agreed bilingual fixture retrieves the expected EN/ES source and supporting fact; the opt-in gate either ran or is reported as a blocker.
- [ ] No content is logged, nothing is cached/persisted by fusion, and no note/embedding/index state is written.
- [ ] `default.json`, dependencies, permissions, manifest, backup rules, strings, navigation, screenshots, and `init.sh` are unchanged.
- [ ] Evidence is fresh and reproducible; `feature_list.json` and `PROGRESS.md` reflect `passing`, not `accepted`.
- [ ] Durable docs describe the as-built fusion contract and its residual tuning risks.

## Risks and Open Questions

- **Threshold and weights are starting values.** `0.4/0.6` and `0.4` come from discovery, not from an evaluated sweep. Tune only against the agreed fixture and record the change; do not add an exhaustive comparison or benchmark campaign.
- **Relative lexical normalization.** Max-normalization makes the strongest lexical hit always `1.0`; a query that shares one rare token with one note can therefore pass through lexical-only evidence. The eventual grounded prompt and final physical insufficient-context review are the backstop. Min-max or an absolute lexical floor would change this behavior and needs evidence.
- **Semantic-only evidence is strict.** With a `0.4` threshold, a semantic-only chunk needs `0.667` similarity. Some relevant paraphrase matches may under-fill the context; if the agreed fixture fails, lower the threshold or adjust normalization deliberately rather than loosening assertions.
- **`CHUNKED` notes are weakly represented.** A note without embeddings can appear only as the strongest lexical match (`0.4 * 1.0`); other lexical-only chunks are dropped. This is correct for a semantic-first Ask path but should be revisited by the reindex/recovery work.
- **The 1,336-token budget can return fewer than 5 chunks.** The feature's 5-8 range is a working target; long chunks legitimately reduce the count. No truncation is added here; prompt assembly may later split or trim chunks.
- **Sequential latency.** Semantic embedding plus a full lexical corpus scan runs serially; timings are contextual and must not become a gate. A later optimization may run the retrievers concurrently without changing the contract.
- **Cross-retriever snapshots are not atomic.** A concurrent edit between the semantic and lexical reads can make metadata differ; the spec prefers the later lexical fields and does not add a final re-read or cache.
- **Real quality is still unproven.** JVM control vectors prove mechanics only; the opt-in gate proves the agreed EN/ES source support, while final bilingual airplane-mode MVP acceptance remains a separate physical-device feature.

## As-Built Findings (2026-11-16, implementer)

Recorded during implementation. The plan above is left unchanged; these findings explain the one deviation from it.

- **The shared fixture wrote an invalid `contentHash`, so its edit was not purely additive.** `app/src/androidTest/kotlin/com/thoughts/app/ai/RetrievalFixtures.kt` set `contentHash = "fixture-hash"`, which the production lexical snapshot rejects because it is not a SHA-256 digest. The agreed bilingual fixture could therefore never produce a lexical candidate: the first opt-in hybrid run returned `lexical_candidates=0` and an empty context. The fixture now writes the real lowercase SHA-256 of each body together with the planned additive `expectedFact` per question. No production code, question, note text, or semantic-gate assertion changed, and the accepted `RealSemanticRetrievalDeviceTest` was rerun on the same provisioned model (`1 test / 0 failures / 0 skipped`) to show the fixture change does not disturb the accepted semantic expectation.
- **No tuning was needed.** Both languages reached the expected note at rank 0 with the expected supporting fact present, so the `0.4`/`0.6` weights and the inclusive `0.4` floor stay exactly as planned.
- **All Implementation Tasks above were completed.** The status is `passing` (implementer self-verification), never `accepted`; the owner requires explicit approval before independent validation.
