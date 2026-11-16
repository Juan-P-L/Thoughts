# Independent Validation: lexical-scorer

- Date: 2026-11-16.
- Verdict: **ACCEPT**, by the independent feature validator. Orchestrator persists `accepted`.
- Target: `feature/lexical-scorer`, base `8933f78e9b450b75380e90bd18fa4a7b2a0b59dd` (issue #33), uncommitted worktree.
- Spec: `docs/specs/lexical-scorer.md`.
- Status at validation: `passing` (implementer self-verification only).

The validator reviewed the spec, `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `ARCHITECTURE.md`, durable docs, the complete working-tree diff plus every untracked file, and the raw test/lint evidence. It reproduced the recorded source fingerprint, reran the focused new and writer-regression suites, and reran the scope guards. No source change, commit, or `feature_list.json` status edit was made.

## Findings

No Critical or High findings. No acceptance-blocking Medium finding in the feature implementation.

### Finding 1 (Medium, delivery hygiene; not an implementation defect): untracked `gradle/gradle-daemon-jvm.properties` must not be committed

- Evidence: `git status` shows untracked `gradle/gradle-daemon-jvm.properties` containing `toolchainVersion=25` plus ten `toolchainUrl.*` entries. Its mtime is `2026-11-16 00:28:40`; the planner `./init.sh` logs are `00:09:33`/`00:11:30` and the implementer `./init.sh` log is `00:31:11`. It is not covered by `.gitignore` (`git check-ignore` exit 1) and does not exist in the main checkout. The machine default JVM is OpenJDK `25.0.4`, which is why local builds still pass.
- Why it matters: the file is a generated Gradle daemon-JVM criterion, not feature source. If committed, every clone/CI/agent would require or auto-provision a Java 25 build daemon, contradicting the documented build constraint (Java toolchain 21 in `ARCHITECTURE.md`) and adding an unrelated build-environment change to a backend feature. It also violates the repo security/tooling rule that generated build artifacts stay untracked. A plain `git add -A` would include it.
- Required change: exclude it from the lexical feature commit. Prefer deleting it from this worktree after validation (it is generated); do not add a `.gitignore` rule inside this feature commit. If daemon JVM criteria are wanted by the harness, make that a separate, explicit build-infrastructure change with its own evidence.
- Verification after fix: `git status --porcelain` for the feature commit contains no `gradle/gradle-daemon-jvm.properties`; `bash scripts/gw.sh :app:testDebugUnitTest` still passes from a clean checkout.

### Finding 2 (Low): "preexisting" description of the daemon file is inaccurate

- Evidence: `PROGRESS.md` Session 041 states the daemon properties file is "Preexisting untracked ... preserved and excluded from feature work", but the file was created at `00:28:40` today, between the planner and implementer runs of this issue.
- Why it matters: future sessions reason from `PROGRESS.md`; calling a locally generated artifact "preexisting" hides how it appeared.
- Required change: when `PROGRESS.md` is next edited, describe it as a locally generated Gradle artifact created during this worktree's runs and excluded from the commit. No code change.

### Finding 3 (Low): four edited docs lost their trailing newline

- Evidence: working-tree `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/risks-and-open-questions.md`, and `docs/technical-discovery.md` end without a final newline while `HEAD` versions end with one (`git show` last bytes `.. 0a`). `git diff --check` does not flag it, but every diff shows `\ No newline at end of file`.
- Why it matters: diff noise and inconsistent file hygiene; harmless to behavior.
- Required change: restore one trailing newline in those four files (docs-only, no re-verification needed).

### Finding 4 (Low): dispatcher wording overstates production wiring

- Evidence: spec `## Implementation Findings` and `ARCHITECTURE.md` say `RetrievalModule` supplies the retriever's injectable dispatcher, but `RetrievalModule.provideLexicalRetriever` calls `ChunkLexicalRetriever(corpus, manifests)` and relies on the constructor default `Dispatchers.Default`.
- Why it matters: the contract requirement (injectable background dispatcher, production default) is satisfied and tests inject test dispatchers, so behavior is correct; only the documentation claim is stronger than the code.
- Required change: either pass an explicit dispatcher from the module or reword both statements to "constructor-injectable dispatcher, production default `Dispatchers.Default`".

### Finding 5 (Low): one test name exceeds what it asserts

- Evidence: `IndexManifestRepositoryTest.failedTransformRollsBackAndEmitsNothing` asserts rollback and identity-preserved exception propagation but collects no `observe()` emissions, so the "emits nothing" half is unverified (the behavior is nevertheless covered by `updateCreatesOneRowObservesCommittedChangesAndSkipsEqualValues`).
- Required change: add the observation assertion or rename the test to `failedTransformRollsBackAndPropagates`.

### Notes (no action required)

- `Bm25LexicalScorer.take(limit)` assumes a caller-validated limit; the only production entry point validates `1..MAX_RESULT_LIMIT` before storage, and the scorer is `ai`-internal.
- New imports in `RetrievalModule`/`AiEntryPoint` are appended out of alphabetical order; cosmetic only.
- The concurrent manifest test relies on 5 s executor timeouts; generous for the observed run time, not observed flaky.

## Scenario verification

| Scenario | Evidence | Result |
| --- | --- | --- |
| 1. Bilingual normalization and exact tokens | `LexicalTokenizerTest` 6 (ROOT lowercase, NFD, `García`/`García` decomposed, `REUNIÓN`, Markdown, `año`/`ano`, `Mar` vs `María`, `2026-11-16`, `16/11/2026`, `may`, Turkish default locale, punctuation-only); `Bm25LexicalScorerTest.noMatchPrefixAndEmptyInputs...`; `repeatedQueryTokensAndInputOrderDoNotChangeScores` | Pass |
| 2. Empty input and no match | `LexicalRetrieverTest.zeroTokenQueriesBypassAllStorageAndVersionPublication` (empty, punctuation, stopword-only; corpus reads 0, manifest null); `emptyCorpusDoesNotPublishAndNoMatchNonemptyCorpusPublishesNeutralManifest`; persistence `quasar` returns empty with 6 eligible chunks; no NaN/infinity/zero-success values reachable (finite `>0` filter plus `avgL` clamp and zero-body branch) | Pass |
| 3. BM25-lite arithmetic | `Bm25LexicalScorerTest` hand-calculated cases. Validator recomputed independently: `ln(2)*4.4/3.5 = 0.8713850269…`; `ln(8/3)*(4.4/4.1+2) = 3.0142557531…`; `2*ln(1.2)`; `ln(1.2)*2.2/1.6 = 0.2506921405…` | Pass |
| 4. Names, dates, and source mapping | `LexicalRetrievalPersistenceTest.bilingualNamesDatesAccentlessAndTitleOnlyTermsFindTheExpectedSources` with the agreed EN/ES fixture plus gardening/cooking distractors: every question returns the intended note first with current title, ordinal 0, original text, UTF-16 `0..length` offsets and finite positive score | Pass |
| 5. Current eligible sources | `onlyCurrentChunkedAndIndexedNotesParticipateWithoutAnyVectors` (all six `IndexState` values, soft-deleted note, orphan chunk; `scoredChunkCount = 2`, no vectors seeded); `offsetsHashesTextAndVersionAreValidatedBeforeCorpusStatistics` (negative ordinal, wrong version, negative/equal/oversized offsets, mismatched text, bad and uppercase hash); adapter reads note+chunk in one `callInReadTx` | Pass |
| 6. Determinism and limits | `tiesDuplicatesLimitsAndMultipleChunksOfOneNoteAreDeterministic` (duplicate chunk id collapse, `(-score, chunkId)` order, two chunks of one note retained); `defaultAndMaximumLimitAreAppliedWithoutTruncatingStatistics` (8 default, 20 max, 25 scored); `invalidLimitsFailBeforeStorage` (`-1, 0, 21, MAX_VALUE` before corpus read/manifest) | Pass |
| 7. Mutations and manifest preservation | `titleBodyReplacementDeletionRestoreAndPurgeAreFreshOnEveryCall` (title/body/re-chunk/soft-delete/restore/purge without cache); `sourceAndLexicalMarkerSurviveReopeningTheStore`; `coherentReadSnapshotRetainsSourcesWhileAnotherTransactionReplacesThem`; `IndexManifestRepositoryTest.concurrentFieldTransformsAcrossRepositoryInstancesPreserveEveryMarker` (3 concurrent instances, one row, all fields, reopen) and `updateCreatesOneRow...SkipsEqualValues`; writer regressions in `IndexNoteUseCaseTest`/`EmbedNoteUseCaseTest` prove the atomic transform preserves unrelated fields | Pass |
| 8. Cancellation and failure | `cancellationBeforeReadingAndDuringTheSnapshotPublishesNothing`; `cancellationDuringScoringNeverReturnsOrPublishesPartialResults` (cancel mid corpus traversal); `corpusFailuresPropagateWithoutPublishingAMarker`; `actualStorageFailurePropagatesInsteadOfReturningPartialHits` (closed store); `scoringChecksCancellationDuringTheCorpusPass`; cancellation checked in tokenizer, per document, per query term, and before publication. No model/network path exists in the graph | Pass |

## Checklist

| Validator checklist item | Result |
| --- | --- |
| All scenarios, exact arithmetic/stopwords/ties, and source mapping pass | Pass |
| Model-free CHUNKED eligibility is correct; Home/semantic behavior is preserved | Pass - no vector/model dependency; `EmbeddingSemanticRetriever`, `SemanticRetrieval.kt`, `NoteSearch` and all UI files are untouched |
| No stale cache, main-thread corpus scoring, swallowed cancellation, content logging, or state mutation | Pass - fresh snapshot per call, read on `@IoDispatcher`, scoring on a background dispatcher, `ensureActive()` throughout, no logging, only the manifest marker is written |
| Version accurately describes on-demand processing; concurrent manifests preserve unrelated fields | Pass - marker semantics documented in `ARCHITECTURE.md`, `docs/domain-model.md`, `CONTEXT.md`, technical discovery and risks; atomic `update` proven on a real store |
| Evidence is fresh; no invented physical QA, benchmark, or final bilingual acceptance | Pass - evidence names the working tree and fingerprint; no device/benchmark claim |
| Docs/state/evidence are current; accepted history and feature boundaries remain intact | Pass - only the `lexical-scorer` record changed in `feature_list.json`; all 15 accepted records preserved |

## Verification inspected and rerun

| Check | Result |
| --- | --- |
| Full unit evidence (implementer, reused) | 52 suites / 381 tests / 0 failures / 0 errors / 1 intentional `RealModelPackDownloadTest` skip; XML written `00:47:44`, after the last `app/src` edit `00:44:16` |
| New suites | `LexicalTokenizerTest` 6, `Bm25LexicalScorerTest` 9, `LexicalRetrieverTest` 10, `LexicalRetrievalPersistenceTest` 7 = 32 tests, 0 failures |
| Manifest/writer regressions | `IndexManifestRepositoryTest` 5 (3 new), plus 1 new each in `IndexNoteUseCaseTest` (10) and `EmbedNoteUseCaseTest` (17) |
| Lint evidence | `app/build/reports/lint-results-debug.xml` (00:47:58): 4 warnings only - `ModifierParameter`, `DataExtractionRules`, `ObsoleteSdkInt`, `UsableSpace`; 0 errors |
| Fingerprint reproduction | 331 `app/src` files, canonical algorithm from the recorded evidence: SHA-256 `1c5caac4e0a1160380ec7cb1fbc999e3f5fc9c4a3a2d97b223ad683452afd9e8` - exact match |
| Schema guard | `git diff --exit-code -- app/objectbox-models/default.json` exit 0 |
| Whitespace guard | `git diff --check` exit 0 (LF/CRLF notices only) |
| Scope guards | No change to `app/build.gradle.kts`, `gradle/libs.versions.toml`, `AndroidManifest.xml`, `app/src/main/res`, screenshot references, or `init.sh`; `git grep "import com.thoughts.app.(ai|data)" app/src/main/kotlin/com/thoughts/app/feature app/src/main/kotlin/com/thoughts/app/ui` exit 1 (no matches); only `IndexNoteUseCase`/`EmbedNoteUseCase` call `IndexManifestRepository.update`, no other manifest writer remains on get/upsert |
| Independent focused rerun | `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest --tests "com.thoughts.app.ai.retrieval.*" --tests "com.thoughts.app.data.IndexManifestRepositoryTest" --tests "com.thoughts.app.ai.indexing.IndexNoteUseCaseTest" --tests "com.thoughts.app.ai.indexing.EmbedNoteUseCaseTest"` -> exit 0, `BUILD SUCCESSFUL in 18s`, 9 suites / 82 tests / 0 failures / 0 errors / 0 skips; log `C:/Users/JP/AppData/Local/Temp/lexical-validator-focused.log` |
| Not rerun (and why) | Full 381-test suite and `lintDebug` (fresh, fingerprint-matched implementer evidence for an unchanged tree); connected/screenshot tasks (backend-only spec, no UI/resource change); no real-model or benchmark gate exists for this slice |

Freshness note: the independent focused rerun overwrote only the nine selected `TEST-*.xml` files at `01:38:55`; the recorded full-suite counts above come from the implementer XML set written at `00:47:44` before that overwrite and after the last source edit.

## Architecture and scope review

- Layer boundaries hold: `domain/retrieval/LexicalRetrieval.kt` and `domain/repository/LexicalCorpusRepository.kt` are pure Kotlin (no ObjectBox/Hilt/Android); `ai/retrieval` owns tokenization, arithmetic and orchestration; `data/repository/ObjectBoxLexicalCorpusRepository` owns the ObjectBox read transaction; `RetrievalModule` provides the port and `RepositoryModule` binds the adapter; `AiEntryPoint` exposes only domain types. Nothing is wired into Ask AI or any screen.
- `CURRENT_CHUNK_VERSION` is added to `domain/model/Chunk.kt` and `NoteChunker.CHUNKER_VERSION` aliases it at the unchanged value 1, so `data` validates the producer version without importing `ai`. Documented in the spec findings; no schema or behavior change (`default.json` unchanged).
- `IndexManifestRepository.update` evaluates the non-suspending transform inside `store.callInTx` over the latest row, reuses the single row id, skips equal writes and post-commit invalidation, and lets exceptions roll back. Only the two specified writers were migrated; `upsert` still replaces whole rows for fixtures/explicit callers.
- Corpus strategy matches the revised technical discovery: no raw `contains` prefilter, complete eligible snapshot for stable IDF, full-scan cost and linguistic limits recorded in `docs/risks-and-open-questions.md`.
- Non-goals respected: no FTS5, token table, schema, dependency, permission, worker, cache, readiness, UI, string, screenshot, semantic-retriever or Home-search change.

## Security and privacy review

- No secrets, config values, new permissions, new dependencies, or network calls in the diff.
- User text is only tokenized in memory; the corpus adapter validates offsets/hash against the original body and never rewrites it. ObjectBox queries use constant conditions, so there is no query-injection surface.
- Questions, titles, bodies and token streams are never logged; the only persisted addition is the manifest version marker.
- No model, vector or network fallback exists, so the slice cannot leak data off-device.
- Tooling risk: the untracked generated daemon-JVM file in Finding 1 is the only build-environment addition and must stay out of the commit.

## Documentation and harness state

`ARCHITECTURE.md` (Lexical Retrieval section, indexing/manifest wording), `docs/technical-discovery.md` (candidate strategy, on-demand metadata, test coverage), `docs/domain-model.md`, `CONTEXT.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md` and the `lexical-scorer` record in `feature_list.json` describe the implemented behavior accurately. `AGENTS.md`, `DESIGN.md`, `init.sh` and `CONSTRAINTS.md` (absent) correctly stayed unchanged. Only the Low items above remain.

## Commit guidance

Should be committed: the six new `lexical-*` production files (`ai/retrieval/{LexicalTokenizer,Bm25LexicalScorer,ChunkLexicalRetriever}.kt`, `data/repository/ObjectBoxLexicalCorpusRepository.kt`, `domain/repository/LexicalCorpusRepository.kt`, `domain/retrieval/LexicalRetrieval.kt`); the modified `ai/di/RetrievalModule.kt`, `data/di/RepositoryModule.kt`, `feature/ai/AiEntryPoint.kt`, `domain/model/{Chunk,Note}.kt`, `ai/indexing/{NoteChunker,IndexNoteUseCase,EmbedNoteUseCase}.kt`, `domain/repository/IndexManifestRepository.kt`, `data/repository/IndexManifestRepositoryImpl.kt`; the five new and four modified test files; `ARCHITECTURE.md`, `CONTEXT.md`, `PROGRESS.md`, `feature_list.json`, the three updated `docs/*.md`, `docs/specs/lexical-scorer.md`, and this record.

Must not be committed: `gradle/gradle-daemon-jvm.properties` (generated, `toolchainVersion=25`), `local.properties`, ObjectBox host DLLs, and any `build/` output.
