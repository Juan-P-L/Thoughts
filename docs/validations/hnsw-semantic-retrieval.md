# Independent Validation: hnsw-semantic-retrieval

- Date: 2026-11-15.
- Verdict: **ACCEPT**, by the independent feature validator. Orchestrator persists `accepted`.
- Target: `feature/hnsw-semantic-retrieval`, base `43271c4` (accepted embedding-pipeline merge), uncommitted worktree.
- Spec: `docs/specs/hnsw-semantic-retrieval.md`.
- Status at validation: `passing` (implementer self-verification).

The validator reviewed the spec, `feature_list.json`, `PROGRESS.md`, `ARCHITECTURE.md`, durable docs, the implementation diff, and raw test evidence. It made no source changes and reran only scope guards; focused unit evidence was reused because it is fresh (test XML newer than every changed source/test file).

## Findings

No Critical, High, or Medium findings. No blocking Low findings. The implementation matches the contract: a bounded, deterministic, domain-level retrieval primitive that embeds a question once in `QUERY` format, queries ObjectBox's 768-dimension COSINE HNSW index with `min(limit * 4, 50)` candidates, maps hits back to live `INDEXED` chunks and notes, and never writes, caches, retries, or reads `IndexManifest`.

## Scenario verification

| Scenario | Evidence | Result |
| --- | --- | --- |
| 1. Brute-force cosine agreement | `HnswEmbeddingQueryTest` (7 tests) on a real temporary store, 24 vectors, k=5; identical vector < 1e-5; repeated queries stable | Pass |
| 2. Bilingual sources | `RealSemanticRetrievalDeviceTest` (`thoughtsRealRetrieval=1`): 1 test, 0 failures, 0 skipped; both EN/ES questions returned expected note+chunk at rank 0 in top-3 | Pass |
| 3. Bounded candidates | `SemanticRetrieverTest` (12 tests): budget arithmetic `min(limit*4,50)`, cap at `limit`, `candidateLimitReached` | Pass |
| 4. Empty index | `HnswEmbeddingQueryTest.anEmptyIndexReturnsNoNeighbours`, `SemanticRetrieverTest.anEmptyIndexReturnsNoHitsWithoutQueryingSources`, `SemanticRetrievalPersistenceTest.anEmptyStoreReturnsNoHitsFromTheProductionGraph` | Pass |
| 5. Dimension mismatch | `HnswEmbeddingQueryTest.malformedQueriesAreRejectedBeforeObjectBoxAndTheStoreStaysUsable`, `SemanticRetrieverTest.anInvalidQueryVectorFailsBeforeStorageIsQueried` | Pass |
| 6. Deleted/superseded | `SemanticRetrieverTest.deletedSupersededOmnichunkAndMissingSourcesAreDropped`, `SemanticRetrievalPersistenceTest.deletedStaleMissingAndOrphanSourcesAreDropped` | Pass |
| 7. Query embedding contract | `SemanticRetrieverTest.theQuestionIsEmbeddedOnceAsAQueryWithoutTitle`, `embedderUnavailabilityPropagatesUnchanged`, `cancellationIsRethrownNotConverted` | Pass |
| 8. Scope | Scope guards (below) | Pass |

## Verification evidence inspected

| Check | Result |
| --- | --- |
| Unit suites | 48 suites / 0 failures / 0 errors (raw `app/build/test-results/testDebugUnitTest/TEST-*.xml`); new suites `SemanticRetrieverTest` 12, `HnswEmbeddingQueryTest` 7, `SemanticRetrievalPersistenceTest` 6 = 25 tests |
| Screenshot | 38 previews / 0 failures / `diffPercent 0.0` (no reference change) |
| Lint | 0 errors (pre-existing warnings only) |
| Schema guard | `git diff --exit-code -- app/objectbox-models/default.json` exit 0 |
| Whitespace | `git diff --check` exit 0 (only LF/CRLF notices) |
| Opt-in real gate | `RealSemanticRetrievalDeviceTest` 1 / 0 / 0 skipped; EN+ES top-3, logged timings/model version, no note text |
| Connected | 45 tests / 0 failures / 0 errors / 3 skipped (the three opt-in real tests) |

Freshness: test XML modification time (18:42) is later than every changed source and test file (18:09-18:11); no stale evidence.

## Scope guards

- `git diff --name-only` vs `43271c4` shows no `AndroidManifest.xml`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, or `app/src/main/res` change.
- `app/objectbox-models/default.json` unchanged (schema guard exit 0).
- `rg "import com\.thoughts\.app\.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature` returns no matches.
- `rg "nearestNeighbors" app/src/main` matches only `EmbeddingRepository.kt` (interface + impl), `EmbeddingSemanticRetriever.kt` (caller), and a KDoc comment in `EmbeddingEntity.kt`. No schema/annotation change.
- No manifest, dependency, permission, backup, or `init.sh` change.

## Architecture review

- Layer boundaries hold: `domain/retrieval` is pure Kotlin with no Android/ObjectBox/Hilt imports; `ai/retrieval` implements the port; `data/repository` owns the HNSW query; wiring via `ai/di/RetrievalModule` (`@Binds`, `@Singleton`, lazy) and `AiEntryPoint.semanticRetriever()`.
- `feature/` imports no `ai`/`data` type (verified).
- Repository reads run on `@IoDispatcher` through `ObjectBoxRepository.read { }`; no main-thread blocking.
- Candidate mapping uses two bounded `id.oneOf` queries (`ChunkRepository.getByIds`, `NoteRepository.getByIds`), empty input short-circuits with no query.
- Validation happens before ObjectBox: non-positive limit, non-768 vector, non-finite values raise `IllegalArgumentException` in the repository and `EmbeddingUnavailableException` in the retriever.
- `CancellationException` and embedder failures propagate unchanged; question/chunk text is never logged.

## Security/privacy review

No auth, network, secrets, file handling, or external services are involved. Input validation is present at both the repository boundary (`IllegalArgumentException`) and the retriever boundary (`EmbeddingUnavailableException`). ObjectBox queries use typed conditions, not string interpolation. Logs contain only counts, ids, distances, and timings; no note or question text. No Critical/High/Medium/Low security findings.

## Durable documentation

- `ARCHITECTURE.md`: updated (`domain/retrieval` port, extended repository read surface, HNSW query/candidate-budget/validity contract, `AiEntryPoint` addition, Semantic Retrieval section). Pass.
- `docs/domain-model.md`: updated (retrieval result semantics). Pass.
- `docs/technical-discovery.md`: updated (as-built ObjectBox usage, raw-distance rule, candidate budget, filtering, deferred tuning). Pass.
- `docs/risks-and-open-questions.md`: updated (HNSW querying implemented, residual risks). Pass.
- `CONSTRAINTS.md`, `AGENTS.md`, `CONTEXT.md`: correctly left unchanged per spec. Pass.
- `EmbeddingEntity.kt` KDoc updated to describe querying. Pass.

## Handoff

- `feature_list.json`: status `passing` with evidence; orchestrator sets `accepted`.
- `PROGRESS.md`: next ready feature after this acceptance is `lexical-scorer` (depends on `note-chunking-and-index-state`, already accepted).
- No unresolved blockers. Residual risks (ANN recall, combined-condition behavior, budget under-fill, caching deferred) are documented in `docs/risks-and-open-questions.md` and are out of scope for this slice.

## Low notes (non-blocking)

None. The implementation, tests, and docs are consistent with the contract.
