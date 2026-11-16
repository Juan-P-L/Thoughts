# Feature Implementation Spec: Score chunks lexically

## Source Feature

- `id`: `lexical-scorer`; `area`: `retrieval`; `source`: `feature_list.json`.
- `depends_on`: `note-chunking-and-index-state` (`accepted`).
- Planning status: `not_started`; planner-only run on 2026-11-16.
- Base: `8933f78e9b450b75380e90bd18fa4a7b2a0b59dd`; branch `feature/lexical-scorer`; issue #33.
- Planning does not implement, self-verify, or independently accept the feature.

## Relevant Skills

- `.agents/skills/feature-spec/SKILL.md`: planning contract, used by the Codex equivalent of `.opencode/agents/planner.md`.
- No additional feature-area skill applies: existing Kotlin/ObjectBox/tests suffice; no UI, inference, permissions, or testing-infrastructure setup is involved.
- Implementer and validator must load this listed skill and their role-specific skill.

## Goal

Provide deterministic, model-free Kotlin BM25-lite lexical retrieval over current chunk text and current note titles. Return raw positive lexical scores and source identity for later `hybrid-ranking`. Specify bilingual tokenization, title weighting, corpus statistics, length normalization, and focused correctness tests.

## Non-Goals

- Hybrid normalization, fusion, relevance thresholds, note-level deduplication, context assembly, Ask AI screens, prompts, or answers.
- Changes to Home search, semantic retrieval, readiness, note index-state transitions, models, embeddings, or HNSW.
- SQLite/FTS5, token tables, schema/dependency/permission changes, lexical workers, recovery/rebuild sweeps, and caching.
- Stemming, synonyms, translation, phrase/date interpretation, exhaustive benchmarks, or a physical-device/model gate for this slice.

## Job Story

When I ask about a name, date, or term in my local notes, I want lexical retrieval to find matching Spanish or English source chunks so later hybrid ranking can combine exact-word evidence with semantic matches.

## Users And Permissions

- Single local device owner; no accounts, roles, network, or new permissions.
- Retrieval reads notes/chunks and may record only the lexical algorithm version after a successful pass.
- Never write note content, chunks, embeddings, jobs, or results; never log questions, titles, bodies, or token streams.

## Acceptance Scenarios

### Scenario 1: Bilingual normalization and exact tokens

Given composed/decomposed accents, mixed case, Markdown punctuation, names, and numeric dates
When the same tokenizer processes question, body, and title
Then `García`/`garcia`, `REUNIÓN`/`reunion`, and Unicode composition variants match; digit tokens survive; `Mar` does not match `Maria`; query repetitions do not multiply scores.

### Scenario 2: Empty input and no match

Given a blank, punctuation-only, stopword-only, or unmatched query
When retrieval runs
Then it returns no hits without model access; zero-token queries bypass corpus reads and manifest writes; empty/no-match cases produce no NaN, infinity, or division by zero.

### Scenario 3: BM25-lite arithmetic

Given a manually calculable corpus
When scoring runs
Then scores match the formula below within `1e-9`; document frequency counts each chunk once; body frequency saturates; an otherwise equal shorter body scores higher; title matches receive the specified contribution.

### Scenario 4: Names, dates, and source mapping

Given the small synthetic bilingual fixture below and distractors
When its questions run
Then the expected chunk ranks first with a finite positive score and correct chunk/note ids, current title, ordinal, original text, and UTF-16 offsets.

### Scenario 5: Current eligible sources

Given valid CHUNKED/INDEXED sources plus deleted, orphaned, stale, indexing, failed, unindexed, or invalid chunk rows
When a corpus snapshot is scored
Then only valid CHUNKED/INDEXED sources participate in statistics/results; no model/vector is required; no note state changes.

### Scenario 6: Determinism and limits

Given equal scores, reordered input, multiple matching chunks per note, and a limit
When retrieval repeats
Then order is descending score then ascending chunk id, duplicate chunk ids collapse, at most `limit` hits return, and distinct chunks from one note remain available; invalid limits fail before storage.

### Scenario 7: Mutations and manifest preservation

Given a real temporary ObjectBox store
When titles change, bodies are re-chunked, notes are deleted/restored, or the store reopens between searches
Then the next call reflects committed state without caching, each call uses an internally consistent snapshot, and interleaved chunk/embedding/lexical manifest updates retain unrelated fields and one row.

### Scenario 8: Cancellation and failure

Given cancellation before reading or during scoring, or a storage failure
When retrieval executes
Then cancellation/failure propagates, no partial hit list returns, no marker publishes before scoring succeeds, and no model/network fallback runs.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `docs/build-brief.md`, `docs/domain-model.md`, `docs/risks-and-open-questions.md`, `docs/technical-discovery.md`, and design guidance in `DESIGN.md`: revised MVP and lexical scope.
- `ARCHITECTURE.md`, `docs/specs/hnsw-semantic-retrieval.md`, `docs/specs/embedding-pipeline.md`: domain ports, storage boundaries, version ownership. No `CONSTRAINTS.md` or `docs/adr/` exists here.
- `domain/model/{Note,Chunk,IndexManifest}.kt`, `domain/repository/{NoteRepository,ChunkRepository,IndexManifestRepository}.kt`, and corresponding `data/repository/*Impl.kt`: state, offsets/hash/version, persistence.
- `data/repository/ObjectBoxRepository.kt`: `read` dispatches IO but does not open a cross-query transaction. Cached ObjectBox 5.4.2 sources confirm `BoxStore.callInReadTx(Callable<T>)`.
- `ai/indexing/{NoteChunker,IndexNoteUseCase,EmbedNoteUseCase}.kt`: chunk version 1, original-text UTF-8 SHA-256, and two get/copy/upsert manifest writers vulnerable to lost updates.
- `domain/retrieval/SemanticRetrieval.kt`, `ai/retrieval/EmbeddingSemanticRetriever.kt`, `ai/di/RetrievalModule.kt`, `data/di/RepositoryModule.kt`, `feature/ai/AiEntryPoint.kt`: composition and domain interfaces.
- `feature/notes/NoteSearch.kt`: separate accent-folded prefix/AND Home matcher; do not import feature code into retrieval.
- JVM `ai/retrieval/{RetrievalFixtures,SemanticRetrievalPersistenceTest}.kt`, `data/IndexManifestRepositoryTest.kt`, and `ai/indexing/FakeIndexManifestRepository.kt`: fake and real-store patterns. Semantic fixtures use synthetic hashes/offsets; lexical fixtures need valid ones.
- `.agents/skills/feature-spec/references/spec-template.md` and `.opencode/agents/planner.md`: template and runtime role.

### Patterns And Gaps

Keep `feature/` dependent on domain ports, ObjectBox in `data/`, scoring in `ai/retrieval/`, storage on IO, and calculation testable without Android/models. No corpus snapshot, lexical port, BM25 implementation, or atomic manifest transform exists. Existing get/upsert is not a field merge.

## Technical Approach

### Domain Ports And Snapshot

- Add `domain/retrieval/LexicalRetrieval.kt`: `LexicalRetriever.search(question, limit = DEFAULT_RESULT_LIMIT): LexicalSearchResult`; reuse existing default 8 and limit range `1..MAX_RESULT_LIMIT` (20).
- Define `LexicallyScoredChunk` with source fields matching `RetrievedChunk`, replacing `distance` with raw `score: Double`. Do not overload cosine distance.
- `LexicalSearchResult` contains `hits`, `scoredChunkCount` (eligible corpus size), and `scorerVersion` (1).
- Add `domain/repository/LexicalCorpusRepository`, returning `LexicalDocument(chunk: Chunk, noteTitle: String)` snapshots.
- The ObjectBox adapter joins notes/chunks inside one `callInReadTx` on IO, closes queries, and materializes immutable domain values before scoring outside the transaction.
- Include active notes in `CHUNKED` or `INDEXED` only. Embedding completion is not a lexical prerequisite.
- Before statistics, reject missing/deleted sources, non-positive stored ids, negative ordinals, wrong chunk version, invalid offsets, substring/text mismatch, or SHA mismatch.
- Require `chunk.indexVersion == NoteChunker.CHUNKER_VERSION`, `0 <= startOffset < endOffset <= body.length`, `body.substring(startOffset,endOffset) == text`, and lowercase SHA-256 of UTF-8 `text` matching `contentHash`.
- Use the current note title. Snapshot visibility is the committed corpus at the transaction, not suppression of mutations committed afterward; next call reads fresh data. No cache/subscription.

### Candidate Strategy

Score the complete eligible snapshot without a raw ObjectBox `contains` prefilter or arbitrary first-N truncation. This concretizes discovery's allowed scan fallback: raw substrings miss accent-folded/title-only matches, and BM25 needs stable complete-corpus statistics. Update the technical-discovery paragraph explicitly during implementation. The historical 10k estimate grants no capacity/performance guarantee; full-scan cost remains a documented risk. Only returned positive hits are capped by `limit`; token/statistical metadata is transient.

### Tokenization And Stopwords, Version 1

- Apply `lowercase(Locale.ROOT)`, Unicode NFD, remove combining marks, then letter/digit runs matching `[\p{L}\p{N}]+`.
- Never normalize original stored text/offsets.
- Fold `ñ -> n`, consistent with Home; document `año`/`ano` collisions.
- No stemming, prefixes, fuzzy/phrase matching, translation, or locale-sensitive matching.
- Remove the same fixed conservative union from query/title/body:
  - EN: `a an and are as at be been being by for from in is it of on or that the these this those to was were with`.
  - ES: `al con de del el ella ellas ellos en es esa esas ese esos esta estas este estos la las lo los o para por que se su sus un una unas unos y`.
- Retain numbers, month names including `may`, question words, negation, and other names; no minimum length. Proper names equal to stopwords remain a documented limitation; no capitalization heuristics.
- Dates split into numeric tokens: `2026-11-16` and `16/11/2026`; no date-equivalence guarantee. Hyphenated names split.
- Query tokens are distinct and sorted before summation for stable floating-point order. Document multiplicity remains meaningful.

### BM25-Lite Formula

For valid corpus `D`, `N = |D|`, including documents with empty filtered fields, let body length `L(d)` count filtered body tokens and `avgL = max(1.0, sum(L)/N)`. Distinct query set is `Q`. `df(t)` counts chunks containing `t` in body OR title, once per chunk. Use `Double`, `k1=1.2`, `b=0.75`, and `titleBoost=2.0`:

```text
idf(t) = ln(1 + (N - df(t) + 0.5)/(df(t) + 0.5))
body(t,d) = tfBody(t,d)*(k1+1) /
            (tfBody(t,d) + k1*(1-b+b*L(d)/avgL))
score(d,q) = sum over t in Q of idf(t) *
             (body(t,d) + titleBoost*indicator(t occurs in title(d)))
```

Define body contribution as zero when body tf is zero. Title frequency is binary; repeated title words do not inflate it. Body length does not penalize a title-only hit. Empty `N` or `Q` returns no hits. Retain only finite scores `>0`; deduplicate chunk ids, sort by `(-score, chunkId)`, and preserve different chunks of one note.

Dispatch scoring to an injectable background dispatcher. Check cancellation before storage, between document/statistics/scoring iterations, and before marker publication. Propagate failures unchanged.

### Lexical Version And Atomic Manifest Updates

Lexical metadata is per-call token counts, lengths, and corpus statistics; no persistent token index or worker is needed. After a complete successful pass over a nonempty eligible corpus, including no-match queries, publish `LEXICAL_SCORER_VERSION=1`. Empty/stopword queries or empty corpora do not publish it. The marker records successful on-demand algorithm processing, not complete library coverage or persistent statistics.

Add `IndexManifestRepository.update(transform: (IndexManifest?) -> IndexManifest): IndexManifest`. Evaluate its non-suspending transform against the latest row within one write transaction; preserve single-row behavior and notify observers after commit. Avoid a write/event when unchanged.

Lexical publication changes only its field, preserving embedding/chunking/HNSW/timestamps. An absent manifest uses neutral unrelated values (`""`, `0`, null timestamps). Never lower a newer lexical version.

Migrate only `IndexNoteUseCase.recordChunkManifest` and `EmbedNoteUseCase.recordEmbeddingManifest` to the atomic transform, preserving current field ownership/defaults/timing; update affected fakes/tests. This supporting fix prevents old get/upsert writes from erasing concurrent lexical markers. Retain `upsert` for existing replacement/fixture uses. No state, scheduler, retry, readiness, or rebuild change.

### Composition

Implement pure `Bm25LexicalScorer` and coroutine orchestration `ChunkLexicalRetriever`. Bind the corpus adapter in `RepositoryModule`, retriever in `RetrievalModule`, and domain-returning `AiEntryPoint.lexicalRetriever()`. Do not wire an unfinished Ask screen or modify `SemanticRetriever`.

## Expected File Changes

- Create `app/src/main/kotlin/com/thoughts/app/domain/retrieval/LexicalRetrieval.kt` and `domain/repository/LexicalCorpusRepository.kt`.
- Create `app/src/main/kotlin/com/thoughts/app/ai/retrieval/{LexicalTokenizer,Bm25LexicalScorer,ChunkLexicalRetriever}.kt`.
- Create `app/src/main/kotlin/com/thoughts/app/data/repository/ObjectBoxLexicalCorpusRepository.kt`; modify DI modules and `feature/ai/AiEntryPoint.kt`.
- Modify `domain/repository/IndexManifestRepository.kt`, `data/repository/IndexManifestRepositoryImpl.kt`, the two manifest-writer methods, and affected fakes.
- Add JVM `LexicalTokenizerTest`, `Bm25LexicalScorerTest`, `LexicalRetrieverTest`, `LexicalRetrievalPersistenceTest` in existing `ai/retrieval/`; extend `data/IndexManifestRepositoryTest.kt` and indexing manifest regressions.
- Reuse `ObjectBoxTestBase` with valid hashes/offsets. Update docs/evidence below.
- No entity/schema/dependency/permission/resource/screenshot-reference/`init.sh` changes.

## Visual Design Impact

UI involved: no. `DESIGN.md` unchanged; no screen, visual state, screenshot, or asset is needed. This backend port enables future Ask AI behavior.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update lexical ports, snapshot/corpus policy, formula/version, dispatcher/cancellation, atomic manifest semantics.
- `CONSTRAINTS.md`: not needed; absent, and current policy locations suffice.
- `AGENTS.md`, `DESIGN.md`, `init.sh`: not needed; operating rules, visual behavior, and startup remain unchanged.
- `docs/technical-discovery.md`: explicitly update candidate strategy and on-demand/version behavior, retaining future hybrid fusion.
- `docs/domain-model.md`, `CONTEXT.md`: reconcile pending lexical wording with on-demand metadata and CHUNKED/INDEXED eligibility; preserve embedding ownership of INDEXED and current readiness.
- `docs/risks-and-open-questions.md`: record scan cost, stopword/name and accent/date limitations; remove only resolved lexical unknowns.
- `PROGRESS.md`, `feature_list.json`: planner evidence now, implementation evidence later; preserve accepted history and avoid passing/accepted during planning.

## Implementation Plan And Tasks

1. Add domain contracts, tokenizer, scorer, and manually calculated unit fixtures.
2. Add real-store corpus snapshot/filtering; prove changes/deletes/reopen without models.
3. Add atomic manifest transform, migrate two writers, update fakes, and prove interleaved marker preservation.
4. Compose retriever/DI/entry point with cancellation, errors, and version publication.
5. Update docs, execute checks, capture revision-specific evidence, and hand off independently.

- [x] All eight scenarios have named tests with no model/network dependency.
- [x] Formula/statistics/tokenization/title boost/source validity/ties match this contract.
- [x] Real-store tests cover version publication and concurrent marker preservation.
- [x] Scope remains lexical plus narrow manifest supporting fix.
- [x] Evidence/docs precede passing; independent acceptance precedes accepted.

## Verification Plan

Startup `./init.sh` runs version and assembleDebug without services. Orchestrator passed main/worktree baselines on the fixed base. Later Gradle calls use `timeout 600 bash scripts/gw.sh <tasks> > /tmp/lexical-scorer-<check>.log 2>&1`; preserve exit status and inspect tail.

- Required implementation checks: `:app:testDebugUnitTest`, `:app:lintDebug`. Unit task compiles changed debug sources, so avoid duplicate standalone assemble.
- Unit cases: hand-calculated formula/IDF/length/title, repetition, zero-length/empty corpus, Turkish-locale independence, accents/ñ/digits/stopwords/month names, exact rather than prefix tokens, ties, limits, cancellation/errors.
- Real-store cases: snapshot/source validity; excluded states; offset/hash/version rejection; current title; replacement; delete/restore/purge/reopen; CHUNKED without embeddings; single manifest; observation; controlled interleaved marker updates.
- Small proposed lexical fixture: EN title `Alice Morgan launch`, body `Alice Morgan will launch Orion on 2026-11-16.`; ES title `Reunión García`, body `Lucía García presentará el proyecto Atlas el 18/11/2026.`; EN title `May review`, body `The review is scheduled for May 2027.`; gardening/cooking distractors.
- Questions: `When will Alice Morgan launch Orion?`, `¿Cuándo presentará Lucía García el proyecto Atlas?`, `May 2027 review`, exact numeric dates, title-only terms, accentless variants, absent `quasar`. Require intended source first; these proposed deterministic examples do not assert owner agreement on final physical QA data.
- Scope guards: `git diff --check`; `git diff --exit-code -- app/objectbox-models/default.json`; inspect unchanged dependencies/permissions/resources/model pins and no feature imports of ai/data.
- No new connected/navigation/screenshots are required for this backend-only flow; real-store JVM integration verifies persistence. Run those surfaces only if implementation unexpectedly changes them.
- No real-model or exhaustive benchmark gate. Validator reuses fresh raw evidence and reruns only missing/stale/contradictory focused checks.

## Evidence To Capture

Record base SHA and exact source/test fingerprint or implementation revision; commands/exit codes/logs/XML counts/failures/skips/lint/schema guards and named regression cases in `PROGRESS.md` or `feature_list.json`. Distinguish planned checks from executed ones. Planning produced this contract only.

## Validator Checklist

- [ ] All scenarios, exact arithmetic/stopwords/ties, and source mapping pass.
- [ ] Model-free CHUNKED eligibility is correct; Home/semantic behavior is preserved.
- [ ] No stale cache, main-thread corpus scoring, swallowed cancellation, content logging, or state mutation.
- [ ] Version accurately describes on-demand processing; concurrent manifests preserve unrelated fields.
- [ ] Evidence is fresh; no invented physical QA, benchmark, or final bilingual acceptance.
- [ ] Docs/state/evidence are current; accepted history and feature boundaries remain intact.

## Implementation Findings

- `CURRENT_CHUNK_VERSION` is shared in `domain/model/Chunk.kt`, with `NoteChunker.CHUNKER_VERSION` retained as an alias at the same value 1. This narrow supporting adjustment lets the storage adapter validate the producer version without a data-to-ai dependency; it changes no schema or behavior.
- Production composition supplies the retriever's constructor-injectable scoring dispatcher through `RetrievalModule` (default `Dispatchers.Default`). ObjectBox corpus reads use the existing IO dispatcher. The public domain contract remains unchanged.