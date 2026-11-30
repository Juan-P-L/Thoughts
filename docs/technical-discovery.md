# Technical Discovery

## MVP Revision and Baseline

The 2026-11-12 product scope in `docs/build-brief.md` keeps Summarize, hybrid Ask AI, provenance, index state/reindex, existing planned recovery, and accessibility. Other Transform presets, the dedicated Generate note action, advanced diagnostics, stress testing, and exhaustive benchmarks are deferred. Local `main` at `90a682a` includes accepted `summarize-selection`; this document separates that implementation from revised behavior still to implement. No harness, feature spec, or code was changed by this discovery revision.

## Product Surface

- Native Android app built with Kotlin and Jetpack Compose.
- Phone-first MVP: portrait layouts, 16 dp margins, 48 dp touch targets. Tablet and foldable two-pane layouts are out of scope for the MVP, but layouts must not break at 320 dp width or with large font scales.
- `minSdk 29` (Android 10). `compileSdk` and `targetSdk` use the latest stable Android SDK at implementation time.
- Spanish and English UI through Android resources; AI responses follow the UI language.
- Each new execution, including Retry after stop/failure, takes the current UI language. Running generations and existing drafts retain their original language.
- No web, desktop, iOS, or backend surface.

## Candidate Stack

| Concern | Decision | Notes |
| --- | --- | --- |
| UI | Jetpack Compose + Material 3 | Compose BOM, Material 3, dynamic color optional. |
| Navigation | Navigation 3 | Adopted at bootstrap from the official `empty-activity` template (`androidx.navigation3` `1.0.1`). Supersedes the earlier Navigation Compose decision. `app-navigation-shell` implements the multiple-back-stacks recipe: one `rememberNavBackStack` per top-level route (Notes, Transform, Ask AI), saveable-state and ViewModelStore entry decorators, and "exit through home". The selected route is stored as a saveable index because `NavKey` is not bundle-saveable; `rememberNavKey` does not exist in `1.0.1`. Settings, the editor and the typed Transform prompt are nested routes, never bottom-bar items. |
| Architecture | MVVM + unidirectional data flow | Immutable UI state, `StateFlow`, use cases for AI, indexing, and retrieval. |
| DI | Hilt | Standard Android integration; confirm version compatibility with LiteRT-LM metadata. |
| Persistence | ObjectBox | Notes, tags, chunks, embeddings, AI jobs, model packs, provenance, local metrics. `objectbox-domain-storage` ships the annotations, schema, mappers and suspending CRUD repositories; reactive Flow queries are added by the UI feature that needs observation. |
| Vector search | ObjectBox HNSW | `@HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE)` on the chunk embedding property. |
| Lexical retrieval | Kotlin BM25-lite scorer over ObjectBox data | ObjectBox has no FTS/BM25; tokenize and rank candidates in Kotlin. |
| Home search | Pure Kotlin title/body lexical matching | Local, synchronous search over active notes; all query terms must match and title matches rank above body-only matches. This is separate from BM25-lite AI retrieval. |
| Preferences | DataStore | Onboarding, AI setup, theme, language override. |
| Background work | WorkManager for embedding/reindex; in-process chunk stage | The chunk stage is cheap, model-free text processing and runs on an application coroutine scope so save-to-chunk behavior is deterministic and testable. Embedding model load, constraints, retries, and cancellation use WorkManager in `embedding-pipeline`. |
| LLM runtime | LiteRT-LM (`com.google.ai.edge.litertlm:litertlm-android`) | Load the pinned `gemma-4-E2B-it.litertlm` (2,588,147,712 bytes) from an absolute device path on LiteRT-LM0.19.1 CPU; no backend matrix/fallback was added. |
| Embedding runtime | MediaPipe Text Embedder (`com.google.mediapipe:tasks-text`) | Load the EmbeddingGemma 300M `.task` bundle (`embedding_gemma.task`, 183,816,181 bytes). Use `TextFormatContext` for retrieval query/document formatting. |
| Micro-framework | Kotlin coroutines + Flow | Streaming tokens, cancellation, structured concurrency. |
| Serialization | Kotlinx Serialization | Model pack manifest and export/import metadata. |
| Export/import | Storage Access Framework | User-chosen ZIP location; no storage permission required. |
| Markdown | Minimal in-house renderer or lightweight Compose Markdown library | MVP supports headings, bold, italic, lists, checklists, links, code, and paragraphs. |
| Download | `HttpURLConnection` resumable client behind an injectable port | Download to app-specific external files (`models/`), verify exact size and streaming SHA-256, install atomically, pass the absolute path to the runtime. No third-party HTTP client; tests use a deterministic fake body flow instead of MockWebServer. |

MediaPipe LLM Inference (`.task`) is the legacy alternative for the language model. The official Android guide now routes to LiteRT-LM, and LiteRT-LM is the production path for new projects. The MVP uses LiteRT-LM. The `.task` build of Gemma 3 1B exists and can be used if the course explicitly requires MediaPipe LLM Inference.

Suggested module shape for the MVP: a single `app` module with package boundaries (`data`, `domain`, `ai`, `feature.notes`, `feature.ai`, `feature.settings`) or a small multi-module split (`:core:data`, `:core:ai`, `:app`). Do not over-modularize before the workflow is proven.

## On-Device Model Candidates

The integrated generation stack uses the owner-selected standard Gemma4 E2B IT and unchanged EmbeddingGemma300M task. Required quality is same-language EN/ES on the compatible physical phone. Verified combined files total2,771,963,893bytes (~2.77GB decimal); about6GBfree is recommended for download/checksum/temporary-copy fallback. Candidate alternatives below are background context, not a requirement to reopen model selection or benchmark every runtime for this MVP.

### Language Model

| Candidate | Approx. size | License | Role |
| --- | --- | --- | --- |
| Gemma 4 E2B IT standard `.litertlm` | 2,588,147,712 bytes | Apache License 2.0 | Current integrated owner-selected generation artifact; same-language-v1 physical evidence, CPU0.19.1. |
| Gemma 3 1B IT INT4 QAT `.litertlm` | 529 MB | Gemma license | Historical original control, not the current pin. CPU memory around 1.0 GB in the published benchmark; 2,048-token KV cache in the 529 MB build. |
| Qwen3-0.6B `.litertlm` | ~0.6 GB | Apache 2.0 | Fallback if Gemma quality or license is a problem. |
| Gemma 4 E2B IT `.litertlm` | ~2.6 GB | Gemma license | Too large for the target device. |
| Gemma 2 2B `.task` | ~1.5 GB or more | Gemma license | Not recommended: larger download and higher memory pressure on a 6 GB device. |

### Embedding Model

| Candidate | Approx. size | Dimensions | Max tokens | Notes |
| --- | --- | --- | --- | --- |
| EmbeddingGemma 300M `.task` | 183,816,181 bytes | 768 | 512 | Selected. Multilingual, supported by MediaPipe Text Embedder, good Spanish/English retrieval. The official versioned MediaPipe bundle adds the required tokenizer to the unchanged raw weights. |
| Universal Sentence Encoder | ~100 MB | 512 | 256 | English-centric; not suitable for the bilingual MVP. |

### Runtime Rules

- The LLM model file lives outside the APK and outside `assets/`. The app passes an absolute path to `EngineConfig`.
- LiteRT-LM `0.19.1` ships Java 21 bytecode, so the app compiles and runs its toolchain on Java 21
  (`compileOptions` plus `kotlin { jvmToolchain(21) }`). This is a build requirement, not a preference.
- `Engine.initialize()` runs on a dedicated single-thread executor, never on the main thread.
- One executor owns the engine and conversation; creation, streaming, cancellation, and cleanup run
  there. The ViewModel only receives the generator's events.
- `LiteRtLmEngine` is a lazy singleton: before the first load it requires an `INSTALLED` LLM row that
  matches `PinnedModelPack.matchesInstalled` and an on-disk file whose size matches the pin; it reuses
  the loaded model for the process and keeps it after each request.
- Close each conversation before the engine, each exactly once. Call `cancelProcess()` before
  `close()` in `NonCancellable` cleanup. Never close an engine whose `initialize` failed.
- The 2,048-token build caps output at about 512 tokens; the adapter also stops appending past
  `maxOutputTokens * 4` characters as a backstop.
- GPU backend requires `libvndksupport.so` and `libOpenCL.so` manifest entries with `android:required="false"`. If OpenCL is unavailable, fall back to CPU.
- Cache the loaded engine for the app session and reuse it across screens.
- Do not bundle the model in the APK. `DownloadManager` can write to `getExternalFilesDir(null)`; `EngineConfig` accepts that absolute path.
- MediaPipe Text Embedder is initialized once on a background thread. Use the same instance for document and query embeddings.
- Set `quantize = false` for embeddings stored in HNSW so ObjectBox receives float vectors. Use L2 normalization if the model does not already normalize.
- Use `TextFormatContext` with `RETRIEVAL_DOCUMENT` and the note title for chunks, and `RETRIEVAL_QUERY` for questions. This is required for EmbeddingGemma quality.

## Retrieval and Generation

### Home Search

Home search scans the active note snapshot already observed by `NotesViewModel`; it does not query
ObjectBox directly, search tags, or use embeddings. Query terms are case- and diacritic-insensitive,
every distinct term must prefix-match a token in the title or Markdown body (so partial words keep
results visible while typing), title occurrences and full-phrase matches receive boosts, and equal
scores preserve the repository's updated-at order. The query is session-scoped and combines with
the AND tag filters. This lightweight library search does not replace the later BM25-lite scorer
used for Ask AI retrieval.

### Transform Selection

`TransformSelectionViewModel` reuses `NoteRepository.observeActive()` and the tag/link revision flows
with the pure `buildNoteList(selectedTagIds = emptySet(), query = "")`; it does not query ObjectBox
or read the Notes tab's query and filters. Selection (`Set<Long>` of note ids) is an in-memory `MutableStateFlow`; the picker always hands off Summarize. After each emission the ViewModel intersects the selection with
the emitted note ids and writes the pruned set back, so a note removed by any writer leaves the count
without an extra query. `handoff()` returns the ids in rendered `updatedAt` order plus the stable
preset id and passes them to the nested route as serializable arguments (`List<Long>`, `String`).
Nothing is persisted and no AI job is created; process death resets the selection, while activity
recreation and prompt back preserve it through the Transform `NavEntry` ViewModel.

The picker now offers Summarize only, without a preset chooser; its selection, count, and source handoff behavior remain. Stable enum/route identifiers and defensive unsupported-route handling remain for compatibility.

### Chunking

- `NoteChunker` (`ai/indexing`) is pure Kotlin and deterministic, with `CHUNKER_VERSION = 1`. Tests
  cover it without a model, database, or device.
- Paragraph boundary: a blank or whitespace-only line. Paragraphs over 250 words split after
  `.`/`!`/`?` followed by whitespace or at a line break. A single sentence over 250 words splits at
  the word boundary before the cap; no-whitespace input stays one chunk.
- Chunks pack whole paragraph/sentence units greedily up to 250 words, target 150-250, and the last
  chunk may be shorter. Adjacent chunks overlap by about 15% of the previous chunk's words, starting
  at a unit boundary near the tail when one fits and otherwise at a word boundary.
- Work on the original `bodyMarkdown` without stripping Markdown or normalizing whitespace. Each
  chunk stores exact UTF-16 `startOffset`/`endOffset` with
  `bodyMarkdown.substring(startOffset, endOffset) == text`, a lowercase hex SHA-256
  `contentHash` of the UTF-8 text, an ordinal from 0, and `indexVersion = 1`.
- The same version is written to `IndexManifest.chunkingVersion`; `lastIndexedNoteAt` records the
  last successful chunk write. Pending embedding/lexical markers stay `""`/`0`.
- EmbeddingGemma 300M supports 512 tokens; `embedding-pipeline` enforces that limit, not the chunker.
- Chunking runs in-process on an application coroutine scope because it is cheap, bounded, and
  model-free. WorkManager is reserved for `embedding-pipeline`, where model loading, constraints,
  retries, and cancellation justify it. `ReindexScheduler` is the seam between the two.
- A version change forces a rebuild. Incremental reindexing replaces chunks and embeddings
  atomically and never mixes versions.

### Hybrid Retrieval

ObjectBox provides HNSW vector search but not full-text search or BM25. The hybrid is built from two independent scores:

1. **Lexical score.** Version-1 Kotlin BM25-lite scans a coherent full corpus of valid active CHUNKED/INDEXED chunks and current titles. The ObjectBox adapter uses a read transaction and validates chunk version, source text/UTF-16 offsets and SHA-256 before computing corpus statistics. It deliberately does not prefilter with raw `contains`: that loses accent-folded/title-only matches and changes IDF. Tokenization lowercases with ROOT, folds NFD marks (including ñ), splits Unicode letters/digits, and removes fixed conservative ES/EN stopwords. It uses exact tokens, k1=1.2, b=0.75 and binary title boost=2.0, orders by descending raw score then chunk id, and caps returned hits at 1..20 (default 8). Transient metadata is rebuilt each call on a background dispatcher; no model, cache, sidecar, or persistent token index is used. Full scans have unmeasured cost; the historical 10k estimate is not a capacity guarantee.
2. **Semantic score.** Embed the question with MediaPipe Text Embedder and call ObjectBox `nearestNeighbors(queryVector, k)` on the HNSW index. Use cosine distance and retrieve more candidates than the final context needs.
3. **Normalize and fuse.** The as-built stage asks both retrievers for the same fixed pool of 20 raw candidates and makes the scales comparable without renormalizing weights: lexical is `raw / maxRaw` over that pool (the strongest lexical hit becomes `1.0`), semantic is `(1 - distance)` clamped to `0.0..1.0`, and the fused score is exactly `0.4 * lexical + 0.6 * semantic`. An absent modality contributes `0.0`, so a lexical-only chunk tops out at `0.4` and a semantic-only chunk at `0.6`; being present with zero similarity is therefore never worse than being absent. Weights and threshold are starting values from discovery, not a sweep result.
4. **Threshold, deduplicate and bound.** Keep scores `>= 0.4` (inclusive) and drop non-finite values, union duplicate chunk ids (best raw lexical score, closest distance, lexical metadata when both pools contain the chunk), keep at most 3 chunks per note, and return 6 chunks by default with a hard maximum of 8. Ties break by fused descending, then semantic similarity, then lexical score, then ascending chunk id. Chunks are added in fused-rank order while they fit the 1,336 estimated-token context budget (`2,048 - 512 - 200`), each costing 16 overhead tokens plus title and text at `ceil(chars / 4)`; an oversized chunk is skipped without truncation and the scan continues, so the budget may legitimately return fewer than 5 chunks. No candidates or no candidate above the floor is an empty retrieval result, never a placeholder chunk. The semantic retriever runs before the lexical one, so a missing embedder fails fast before the full-corpus scan.
5. Build a context block with note titles, note IDs, and chunk text. The model must answer only from this block. The grounded-answer stage below assembles the request and refusal path; ranking itself calls the on-device embedding model for the question but no generation model.

If the Kotlin lexical scorer does not reach the retrieval-quality target, add a SQLite FTS5 sidecar for lexical candidates in a later iteration. The MVP does not carry a second database.

### ObjectBox HNSW Configuration

- Store the embedding as a `FloatArray` property with `@HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE)`.
- `objectbox-domain-storage` declares the annotation and proves that 768-float vectors persist
  across a store reopen. Generated `MyObjectBox.java` contains
  `.hnswParams(768, ..., HnswDistanceType.Cosine, ...)`; the model JSON only records that `vector` is
  indexed. `hnsw-semantic-retrieval` implements the query with the resolved 5.4.2 API
  (`Property.nearestNeighbors`, `.and(modelId.equal(...))`, `Query.findWithScores()`); exhaustive
  insert/delete benchmarks and recall tuning are deferred.
- The existing starting guidance is `neighborsPerNode = 30` and `indexingSearchCount = 100`. Validate retrieval correctness on the small bilingual fixture set; broad parameter tuning is deferred.
- Insert embeddings inside a transaction during note indexing.
- Delete the old embedding object before inserting the new one when a chunk changes.
- Keep the vector cache hint modest for the target device; do not rely on the 2 GB default.
- Check expected source retrieval on the agreed fixture set. Observed latency is informative; exhaustive recall/latency benchmarks are deferred.

### Model Pack Download

- `domain/download/ModelPackHttpClient` is the test seam: one `execute(ModelPackHttpRequest)` call
  returns a status, optional `Content-Range` start/total, content length, and a cold
  `Flow<ByteArray>` body. Production is `HttpUrlConnectionModelPackHttpClient`; JVM tests use
  `FakeModelPackHttpClient`. No MockWebServer, OkHttp, or Ktor dependency is added.
- The production client rejects non-HTTPS URLs before connecting, sends `Accept-Encoding: identity`
  and `Range: bytes=<n>-` only when resuming, uses 15 s connect / 30 s read timeouts, follows
  platform redirects, streams 64 KiB chunks, and disconnects the connection when the body finishes
  or is cancelled. Error responses are disconnected immediately because the engine never reads their
  body.
- Resume is file-based: `models/<fileName>.part` is the source of truth and its length becomes the
  `Range` start. A `206` must report a `Content-Range` start equal to that length and a total equal
  to the pinned size. A `200` means the server ignored Range: the partial is truncated and rewritten
  from zero. `416` verifies when the partial is already complete and otherwise deletes it and
  retries from zero.
- The final file `models/<fileName>` is created only after the partial length equals the pinned size
  and its streaming SHA-256 (64 KiB buffer, lowercase hex) matches the manifest. Installation fsyncs
  the partial, replaces the old final only after verification, and renames; a filesystem that cannot
  rename over the final uses a `final.tmp` copy fallback.
- Storage preflight compares usable space in the models directory against the remaining bytes plus a
  64 MiB safety margin. `File.getUsableSpace()` is advisory, so write/verify failures are still
  handled as `FAILED`. External app storage is preferred; `filesDir/models` is the fallback when it
  is unavailable.
- Production pins are a single compile-time `PinnedModelPacks.PRODUCTION` constant with one entry
  per role: the LLM is the official Gemma 4 E2B IT artifact
  `gemma-4-E2B-it.litertlm` (`LITERTLM`, 2,588,147,712 bytes, Apache 2.0) and the embedding
  `embedding_gemma.task` (`TASK`, 183,816,181 bytes), each with its
  lowercase SHA-256. The LLM comes from the immutable Hugging Face revision
  `2e12bfd869b2962984f97a1f2a26807316d534cc`; the embedding task comes from the official
  MediaPipe versioned source (see correction below); the notice and licence texts
  live in `model-packs/`. No pack is mirrored in a project release: the official sources are
  public, ungated and immutable per revision/version. Changing a pin is an explicit artifact action that
  needs a new immutable revision or versioned path plus re-verification. Validation still rejects
  partial pins, non-HTTPS URLs, non-lowercase-64-hex digests, non-positive sizes, blank versions, and
  unsafe file names. There is no
  remote manifest fetch or update check.
- Retry policy: three attempts with 1 s initial backoff, 2x multiplier, 8 s cap. `408`, `429`, `5xx`,
  IO/timeouts, and clean truncated bodies are retryable and resume from the partial; other `4xx`
  responses are fatal. Checksum/size corruption deletes the partial and is not auto-retried. Tests
  inject zero delays.
- The engine is a cancellable suspend API, not WorkManager/foreground work. The application-scoped
  `ModelSetupCoordinator` owns the caller, progress UI, retry action, and session lifetime. The shell
  resolves `AiEntryPoint` at startup, so the downloader graph is constructed and
  `FileModelPackFileStore.forContext` may create the app-private `models/` directory; no request is
  sent and no runtime is loaded until the user starts a download after accepting the terms.
- Permission/dependency decision: `android.permission.INTERNET` is declared once for this download.
  `app/build.gradle.kts` excludes `com.google.android.datatransport:transport-backend-cct`, the only
  network-capable upload backend in the MediaPipe telemetry chain, while `transport-runtime` stays
  on the runtime classpath for MediaPipe linking. `dependencyInsight` reports no CCT backend and the
  merged manifest contains only `transport-runtime` scheduling components.

### AI Readiness and Setup

- `deriveAiReadiness` is pure and takes only `List<ModelPack>` plus the single `IndexManifest`. It
  treats `INSTALLED` as the only usable pack state, keeps the first row per role, and derives the
  ordered blockers. Transform needs the language pack; Ask needs both packs and a usable index
  (`embeddingModelId` non-blank, `hnswIndexVersion > 0`). Product `READY` requires both capabilities,
  and the embedding pipeline writes these markers after a successful note pass.
- Observation is revision-counter based, not an ObjectBox reactive query:
  `ModelPackRepository.observeAll()` and `IndexManifestRepository.observe()` emit immediately and
  re-query after successful writes. No entity, column, index, or schema change is involved.
- `ModelSetupCoordinator` runs on the existing `@ApplicationScope` (`SupervisorJob +
  Dispatchers.Default`) and is a `@Singleton`. One session at a time, LLM then EMBEDDING, and it
  survives leaving the setup screen; a process kill cancels it and the `.part` resume remains the
  recovery path. License acceptance is enforced in `AiSetupViewModel.downloadAll()` and in the button
  state; the coordinator assumes an already-gated caller.
- `InstalledPackEngineWarmup` is the production warm-up seam. It reads no model bytes and loads no
  runtime; it checks that every required row is installed and matches `PinnedModelPack.matchesInstalled`
  across all pin fields. The later LiteRT-LM/MediaPipe loader must replace this binding behind the
  same `AiEngineWarmup` port and keep the visible `Cold -> Warming -> Warm | Failed` contract.
- License acceptance is stored in `ai_setup.preferences_pb` under `gemma_terms_accepted_at` (epoch
  milliseconds) through a `PreferenceDataStore`. The in-app UI shows the verbatim non-translatable
  notice and opens `https://gemma.ai/resources/terms` with `LocalUriHandler` inside `runCatching`; no
  WebView is added and no network call is made by this feature.
- The `AiSetup` route is a nested Navigation 3 destination on the current top-level back stack; the
  shared gate card appears with a reason and setup call to action on Transform and Ask AI. Transform's
  action is enabled only when selection is non-empty and the handshake is `Warm`; its label shows the
  warming copy until then.

### Prompting

- System instruction: answer in the UI language, use only the supplied notes, do not invent facts, and say when the notes do not contain enough information.
- Ask AI: include note titles and IDs in the context so sources can be mapped back. Sources are hidden by default and expandable.
- Revised summary contract: every multi-note selection produces separate sections per source, including related notes. Do not reject a selection for having unrelated topics or invent links between notes. Preserve source identity through intermediate long-input summaries and final output. The v2 generator now enforces source isolation and application-owned labels.
- Summarize as built: `SummaryPrompt` and the domain version constant are both
  `summary-v2`. Each short source gets a separate request; long sources are segmented,
  mapped and reduced only within themselves. There is no cross-source synthesis or topic gate.
  App-owned ordinal headings normalize/escape titles (160-character display limit); prompt titles
  are bounded to 128 characters. Original titles remain in source snapshots/provenance.
  Final bodies stream with bounded prefix classification: ordinary no-newline prose is emitted
  without waiting for the whole line. Model headings/fences/HTML/setext markers cannot impersonate
  or hide source-level sections. Completed output exactly matches normalized deltas.
  A failed later source aborts the job and clears the UI draft; intermediate overflow or reduction
  exhaustion fails explicitly rather than sending oversized input or dropping partials.
  Metrics record one overall successful result; first-token timing excludes synthetic labels.
- Generated Note: keep the accepted summary save contract and the planned Ask AI answer save flow with provenance. The separate free-form Generate note action is deferred.
- Keep prompts in code as versioned templates; snapshot the template version in each AI Job for debugging.

### Language Changes and Execution State

- The reviewed baseline read `LocalConfiguration.current.locales[0].language` in `Navigation.kt`, `AskAiRoute` and `TransformPromptRoute`, so the device locale chose the execution language. Implemented in `app-language-and-ai-guidance`: `AppLanguageStore` (own `app_language.preferences_pb`, English default) is resolved once in `ThoughtsApp`; `AppLanguageProvider` replaces only the `Configuration` locale and provides a delegating `LocalContext` wrapper; the shell passes the resolved `AppLanguage` to Settings, `AskAiRoute`, the `TransformPrompt` factory and `TransformPromptRoute`. The ViewModel seams are unchanged, so each new execution snapshots the value and Retry uses the current one. `LocalConfiguration` is no longer read for AI language.
- Each execution reloads the selected source notes into a snapshot. Inspect source freshness and language freshness separately; unchanged valid input may legitimately yield identical output.
- `LlmSummaryGenerator` passes the request language into the system instruction and the single-pass/map/reduce/synthesis prompts. `LiteRtLmEngine` reuses the loaded model in-process but creates and closes a conversation for each request. An engine cache directory or model reuse alone does not establish stale-response caching.
- Investigate by distinguishing an existing draft, a retained entry/session, a retried job, and a genuinely new session; verify effective locale, captured snapshots, prompt language, actual generation invocation, and runtime lifecycle. No root cause has been reproduced or confirmed in this discovery review.
- Required outcome: each new execution, including Retry, uses the current UI language; existing drafts and running work keep the initial language. Do not invalidate a result merely because it repeats valid text. Diagnostics should use request identity, language, phases, and error/timing metadata without logging note bodies or questions.

### Context Budget

- Start with a 2,048-token context budget for the 529 MB Gemma 3 1B INT4 QAT build. Reserve space for the system prompt, context, and output.
- Summarize retains 512 output reserve, 200 prompt reserve, 1,336 estimated single-note
  input tokens, and 1,100/160 intermediate input/output limits. The estimator is `ceil(chars / 4)`;
  request guards include rendered system/user instructions and output reserve. Segmentation
  budgets subtract bounded title/instruction cost. Every intermediate output is bounded.
  Reduction is limited to three levels; a final request that still cannot fit fails explicitly.
  Constants/version equality and actual request bounds are covered by JVM tests.
- Retrieve 5-8 chunks to fit the 2k budget. If a 4,096-token variant is selected, re-benchmark memory and latency before increasing the context.
- Estimate tokens with a simple character/word heuristic during the MVP; replace it with the model tokenizer only if quality or truncation issues appear.
- Cap output length per action (for example, 400-600 tokens for summaries, 300-500 for answers) to keep latency predictable. Summarize uses the 512-token reserve per source request, not as a global cap that truncates later sources. Total latency/output grow with retained source count; Stop remains available.

## Data and Storage

- ObjectBox database: notes, tags, note-tag relations, chunks, embeddings, AI jobs, AI results, AI sources, model packs, index manifest, local metrics.
- Backup format: version 1 ZIP with one fixed `backup.json` Kotlin-serialization payload. Import is bounded to 64 MiB, validates relationships before mutation, and restores records by same-device ObjectBox IDs in one transaction while keeping unrelated local rows. Index data and model packs are excluded; imported notes become `NOT_INDEXED`, stale derived data for restored notes is removed, and note/tag/link revision flows are notified after commit. Source excerpts/title snapshots survive restore; source chunk IDs are cleared.
- Settings uses SAF `CreateDocument` and `OpenDocument` URI grants for the ZIP streams. No broad storage permission is declared. The file is a plain ZIP that the user stores at a chosen location; encryption and cross-device ID mapping are out of scope.
- `objectbox-domain-storage` establishes the schema: ten `@Entity` rows under `data/objectbox/entity`,
  mappers under `data/objectbox/mapper`, and suspending repositories under `data/repository`. The
  domain models under `domain/model` stay ObjectBox-free.
- The note-tag relation is an explicit `NoteTagEntity(noteId, tagId, createdAt)` join, not an
  ObjectBox `ToMany`/`ToOne`. This keeps tag filtering and export explicit and makes JVM tests
  deterministic. `TagEntity.normalizedName` is `@Unique` and holds the trimmed, lower-cased name, so
  tag identity is case-insensitive while the display `name` keeps its original case.
- Timestamps are `Long` UTC epoch milliseconds in both domain and entity models, a direct mapping
  with no conversion layer.
- ObjectBox 5.4.2 does not persist Kotlin enums directly; enums are stored as their `name` strings
  and mapped back with `valueOf`. `List<Long>` is stored as `LongArray` (`AiJob.sourceNoteIds`), and
  the embedding vector is an optional/nullable `FloatArray` property.
- HNSW index on the chunk embedding property; ObjectBox handles persistence, and
  `EmbeddingRepositoryImpl.nearestNeighbors` now queries it with cosine distance.
- Note list observation: `NoteRepositoryImpl.observeActive()` uses a `MutableStateFlow<Long>`
  revision counter bumped after every note write, mapped to `queryActive()` on the IO dispatcher.
  This keeps the single-writer repository deterministic without new ObjectBox reactive APIs or a
  schema change. `purgeDeletedBefore(cutoffMillis)` finalizes soft-deleted notes left by a dead
  session through the existing `deletedAt` index.
- Tag observation: `TagRepositoryImpl.observeAll()` and `NoteTagRepositoryImpl.observeAll()` reuse
  the same per-repository revision-counter pattern. Both emit immediately and re-query only after a
  write that changes rows; tags are ordered by `normalizedName`, links by `noteId` then `tagId`.
  Cross-repository staleness is accepted: a note purge removes links without bumping the link
  revision, and the pure `NoteListBuilder.buildNoteList()` ignores links to missing notes or tags.
  Adding a shared invalidation channel or `Query.subscribe()` is deferred until a second writer
  exists. The backup repository calls the three repository invalidation hooks after its transaction.
- Tag filtering is in-memory and O(n + m): `NotesViewModel` combines the active-note, tag and
  note-tag flows with the session-scoped selected-tag ids, then builds card tags, filter options and
  the visible list in one pass. Selection is intersected with tags in use (stale ids are pruned), the
  rule is AND over tag ids, and there is no per-note query, no new index and no new schema.
- Notes editor: the body is the authoritative Markdown string. Autosave debounces for 500 ms,
  saves are single-flight behind a `Mutex`, and the editor flushes on top-bar back, system back and
  `ON_STOP`; process death can lose at most the current debounce. Deletes use a session-scoped
  5-second undo window (`softDelete` -> `restore` or `purge`), with only one pending delete.
- Editor tag writes use a second `Mutex`: `getOrCreate()` + idempotent `add()` or `remove()`, then
  the chip list updates only after success. Back and `ON_STOP` flush wait for this mutex, so an
  in-flight tag write is not cancelled. Tag writes never touch the note row, `updatedAt` or
  `indexState`.
- DataStore for simple app preferences that do not belong to the domain model. The `ai_setup`
  preference file now stores only the Gemma Terms acceptance timestamp; it has no schema or backup
  participation beyond the app's existing disabled-backup policy.
- Model files: app-private storage under `models/` (`getExternalFilesDir("models")` with an internal
  `filesDir/models` fallback). The partial is `models/<fileName>.part`; the final is
  `models/<fileName>` and exists only after verification. The filesystem is the resume source of
  truth, so no download progress column is stored.
- Estimated local data for 2,000 notes (about 300 words each): text under 10 MB, chunks about 15 MB, 10,000 embeddings at 768 float dimensions about 30 MB, ObjectBox overhead included in a budget under 100 MB. The model pack dominates storage at about 0.7 GB.
- All timestamps stored in UTC and rendered in the device time zone. Note bodies are UTF-8.

## Integrations

- No backend, no accounts, no sync, no analytics, and no cloud AI.
- The only network operation is the one-time model pack download. The MVP installs one pinned model version and does not check for updates; model updates are a later feature. Downloads use HTTPS with pinned manifest URLs and SHA-256 verification.
- Model hosting: no pack is hosted by this project. The compile-time pinned manifest (one entry per
  role: HTTPS URL, exact size, SHA-256, runtime, format, version, license) points at official sources:
  the LLM at the public, ungated Hugging Face revision
  `2e12bfd869b2962984f97a1f2a26807316d534cc` for `litert-community/gemma-4-E2B-it-litert-lm`, and the
  embedding at the official versioned MediaPipe task bundle. Both pins are verified against the bytes
  served by those URLs. The historical GitHub Release `model-packs-v1` in
  `Juan-P-L/Thoughts-model-packs` stays immutable as history (it carries the retired Gemma3 LLM and an
  earlier embedding artifact) and is no longer referenced by the app. Treating a revision or version
  as immutable remains the rule: a changed artifact requires a new immutable revision/version and
  updated pins. There is no remote manifest fetch and no model update check. Developer sideloading still requires
  `verifyInstalled` and a verified digest. The owner accepted the Gemma Terms for EmbeddingGemma;
  the Gemma 4 E2B artifact declares Apache License 2.0. `model-packs/NOTICE.txt` carries the required
  notices, `model-packs/APACHE-2.0.txt` the Apache 2.0 text, and `model-packs/GEMMA_TERMS.md` the
  Gemma terms.
  Any visibility, distribution-channel, or commercial-use change needs a fresh license review.
- No cleartext traffic. The `INTERNET` permission is used only for model downloads. The
  network-capable MediaPipe telemetry backend `transport-backend-cct` is excluded; only the
  non-uploading `transport-runtime` scheduling classes remain. Revalidate MediaPipe initialization
  when `embedding-pipeline` adds the embedder.

## Authentication and Authorization

- No accounts or login. One local user per device.
- Access is enforced by the Android app sandbox. No app-level roles or permissions.
- Model files and notes are private to the app. Export/import uses the Storage Access Framework and explicit user action.
- There is no revocation or expiry model because there are no shared resources. Deleting the app or clearing its data removes local notes and models.

## Deployment and Operations

- Course/personal prototype: debug and release APKs sideloaded manually onto a compatible physical Android phone. Record the actual acceptance device; Xiaomi Redmi Note 8 Pro is optional.
- Public distribution is out of scope for the MVP. If it happens later, the model pack download must comply with Play policy and model licenses.
- Model packs are versioned independently of the app. The MVP installs one pinned version; model updates are a later feature.
- The app must keep working when the model pack is absent, corrupt, partially downloaded, or incompatible. Notes features never depend on the model.
- A full reindex is an explicit, resumable operation. Incremental indexing runs after note edits.
- Operational ownership is the device owner. No server operations.
- ObjectBox's published terms are an ObjectBox Beta License, not Apache 2.0. The course prototype can use it, but the exact version's license must be reviewed before any public distribution.

## Testing and Verification

- Tests: `chunking` and chunk offsets/hashes are covered by JVM `NoteChunkerTest`; `IndexNoteUseCaseTest` covers the chunk-stage transitions, CAS supersession, failure and manifest markers on fakes; `InProcessReindexSchedulerTest` covers coalescing and serialization; `NoteRepositoryIndexStateTest` uses a real temporary ObjectBox store. Lexical tokenizer/scorer/retriever and real-store suites cover BM25-lite arithmetic, bilingual source mapping, source validity, cancellation, mutation/reopen and atomic manifest preservation. Hybrid normalization and grounded prompt construction remain later coverage.
- Model-pack download tests: the default JVM suite never opens a socket or loads a model.
  `ModelPackDownloaderTest` covers progress ordering, Range resume, `200`-ignores-Range,
  checksum mismatch, overshoot and server-total disagreement, retry/backoff success and exhaustion,
  truncated bodies, storage preflight, cancellation plus resume, unconfigured/invalid synthetic
  manifests, already-installed/adoption, and `verifyInstalled`; `DownloadProtocolTest` covers header
  building, `Content-Range` parsing, and status classification; `FileModelPackFileStoreTest` covers
  file operations, SHA-256 vectors, atomic install, and traversal-unsafe names; `PinnedModelPacksTest`
  asserts the exact fully-configured LLM release and official embedding task pins and the fail-closed synthetic cases;
  `ModelPackDownloadPersistenceTest` uses a real temporary ObjectBox store and proves the row reaches
  `INSTALLED`/`CORRUPT` without a schema change.
- AI readiness tests: `AiReadinessTest` covers the matrix, blocker order, index markers, duplicate and
  missing rows, and `matchesInstalled`; `AiSetupViewModelTest` covers the combined state, license
  gating, single session, progress/error mapping, cancellation, and per-capability preparation;
  `ModelSetupCoordinatorTest` covers LLM -> EMBEDDING order, skip-on-failure, single-flight, and
  cancellation with the real engine and fakes; `InstalledPackEngineWarmupTest` covers
  Warm/NOT_INSTALLED/STALE_PACK/idempotence; `DataStoreLicenseAcceptanceStoreTest` covers default,
  accept, reopening the file, and clear. The default unit suite stays offline and loads no model.
- Summarize tests: `SummaryPromptTest` (8) covers the single-pass boundary, whole-note/segment
  packing, prompt text, language and arithmetic; `LlmSummaryGeneratorTest` (6) covers streamed
  deltas, completed metrics, map order, map failure and cancellation with a fake engine;
  `TransformPromptViewModelTest` (13) covers streaming/coalescing, stop clearing the partial and
  marking `CANCELLED`, edited save, discard, missing/blank sources, unsupported presets and
  interrupted-job cleanup; `GeneratedNotePersistenceTest` (2) uses a real ObjectBox store and proves
  the transaction (result, rank-ordered sources with title snapshots, active AI note, `savedNoteId`,
  reindex schedule); `AiRepositoryInterruptedJobsTest` verifies only non-terminal jobs become
  `FAILED`. The opt-in `RealSummaryDeviceTest` performs the real-model check only when its argument
  and pinned file are present; it is skipped, never faked, otherwise. The default suite stays
  model-free and offline.
- `RealModelPackDownloadTest` is the only socket test and is skipped unless
  `THOUGHTS_MODEL_REAL_DOWNLOAD=1` (checked before any temp directory, client, or network work). With
  the variable set it downloads both production packs into a temporary directory through the
  production `HttpUrlConnectionModelPackHttpClient`, `FileModelPackFileStore`, and
  `ModelPackDownloader`, asserts monotonic progress ending at the pinned size, exact byte size,
  lowercase SHA-256, and `INSTALLED`, then deletes the files. It downloads about 2.77 GB, needs roughly
  3 GB free, and is unsuitable for CI; the default `:app:testDebugUnitTest` run reports it skipped.
- ObjectBox tests: note/tag/chunk transactions, HNSW insert/delete/update, dimension mismatch, provenance on source deletion, migration tests. `objectbox-domain-storage` runs these as local JVM tests via `ObjectBoxTestBase`: a real store in a temporary directory, close-before-delete cleanup, explicit reopen for the note-tag relation, and `Dispatchers.Unconfined` under `runTest`. The ObjectBox Gradle plugin supplies the host native library for local tests, so no emulator is needed. `hnsw-semantic-retrieval` adds `HnswEmbeddingQueryTest`, which compares the real HNSW query with brute-force cosine over the vectors read back from the same temporary store; exhaustive recall/latency benchmarks remain deferred.
- AI fakes: a deterministic `FakeLlm`, `FakeEmbedder`, and `FakeLexicalScorer` for UI and domain tests. Tests must not download or load real models.
- Compose tests: home, editor, selection, transform preview, Ask AI, model setup, error states, empty states.
  `note-editor-crud` adds `NoteEditorCrudTest` (create/edit, activity relaunch, delete/undo/expiry) and
  keeps `AppNavigationTest` green with per-test note cleanup through an instrumented Hilt entry point.
  `transform-note-selection` adds `TransformSelectionTest` (select/deselect/select-all, preset
  single-choice, typed handoff and back preservation, empty state, Notes-filter independence and
  deletion pruning) and updates `AppNavigationTest` to seed a note before the handoff cases.
  JVM coverage includes `NoteRepositoryObservationTest`, `NotesViewModelTest`, `NoteEditorViewModelTest`,
  `TransformSelectionViewModelTest`, `TransformPresetTest` and the Markdown parser/editing suites.
  `ai-readiness-states` adds `AiSetupTest` (notes-only setup and gates, license-before-download,
  remembered acceptance, degraded/ready with seeded pins and index markers, Settings/Transform
  push-back) and updates `AppNavigationTest`/`TransformSelectionTest` to seed an installed language
  pack before the Transform handoff and to wait for the warm action. `summarize-only-transform` replaces
  the old unsupported-preset workaround with a non-exported debug-only activity and explicit
  deterministic generator override, reapplied on activity recreation; the default suite never loads a real model;
  `RealSummaryDeviceTest` is the only opt-in real-model test and assume-skips before touching the
  engine without its argument and pinned file.
- Markdown rendering: a small in-house block/inline parser and Compose renderer (`MarkdownParser`,
  `MarkdownPreview`, `MarkdownEditing`) covers headings, bold, italic, lists, read-only checklists,
  links as styled text, inline code and fenced code. The preview is read-only; the toolbar inserts
  Markdown into the body. No Markdown library was added.
- Screenshot tests for core screens and AI states (notes-only, downloading, indexing, streaming, no sources). Implemented with the Compose Preview Screenshot Testing tool through an AGP test suite: `screenshotTest` targets the debug variant, engine and validation API are pinned to `0.0.1-alpha17`, and references live in `app/src/screenshotTestDefaultDebug/reference/`. Run `updateDebugScreenshotTestDefaultTestSuite` to regenerate and `testDebugScreenshotTestDefaultTestSuite` to compare. The shell slice covers the empty shell in light and dark plus Transform, Ask AI and Settings; `note-editor-crud` adds populated Notes light/dark, empty Notes, 320 dp/1.3x, editor light/dark, preview mode and a Markdown showcase; `transform-note-selection` adds Transform selection light/dark, selected with Key insights, empty, 320 dp/1.3x and the prompt summary; `ai-readiness-states` adds AI setup notes-only, downloading, failed, degraded, ready and 320 dp/1.3x previews plus a warming Transform gate, and updates the Ask AI and Settings references. `summarize-selection` replaces the old prompt-summary reference with streaming, completed, saved, engine-error, unsupported-preset, dark and 320 dp/1.3x summary previews (7 new references).
- Instrumented tests can run on an emulator; final functional/quality acceptance uses a compatible physical phone in airplane mode with the pinned models. Record the device, Android version, model versions, and tested app revision.
- Network assertion: a strict no-network check confirms that AI actions make no requests. Keep the existing injectable HTTP boundary; no new HTTP client is required just to add an interceptor.
- Quality evaluation: use a small agreed Spanish/English fixture set with expected facts and source notes. Cover faithful single-note summaries, related/unrelated multi-note summaries with separate source sections, long inputs, supported Ask AI answers, and insufficient-context cases. Hybrid retrieval and source mapping remain required; exhaustive lexical-only/semantic-only/hybrid comparison and the former mandatory 20-30-question campaign are deferred.
- Language regression checks cover new sessions and Retry after EN/ES changes. Inspect state, snapshots, prompts, and invocation before diagnosing a cache; valid repeated text is acceptable.
- Visual/embedding tests: verify that MediaPipe Text Embedder uses the retrieval query/document formats and that HNSW returns scores in the expected order.
- Performance acceptance checks responsiveness, usable cancellation, and absence of crashes/OOM/ANR through the real workflow. Record observed timings as context. Earlier numeric time/memory targets, exhaustive memory/thermal/battery benchmarking, Macrobenchmark setup, and large-scale stress suites are deferred.
- Resilience tests retain the planned app-kill during download/index, storage failure, corrupt/missing pack, index rebuild/version change, and source-deletion behavior. The manual-only recovery proposal was not adopted; startup recovery and resumable reindex remain as previously defined. Test focused failure paths without requiring an exhaustive stress campaign.

## Observability

- Keep user-facing AI Readiness, model pack state/versions, index state, reindex, and actionable errors/retry. These are basic operation and recovery, not deferred advanced diagnostics.
- Existing local timing/error metadata can support investigation without becoming a new dashboard requirement. A detailed diagnostics screen, score inspectors, expanded metric collection, and debug export are deferred.
- Logs never contain note content or user questions by default. No telemetry or cloud reporting is introduced.
- The summarize path logs `model_load_ms` plus `first_token_ms`, `elapsed_ms`, `source_count` and
  `map_steps` from the AI layer. Neither log includes note text or the prompt.
- No telemetry, analytics, or cloud crash reporting in the MVP.

## Constraints

- Acceptance device: a compatible physical Android 10+ phone capable of running the pinned models. No specific brand, chipset, GPU, or Redmi Note 8 Pro is mandatory. CPU remains the implemented LLM default; GPU comparison is not an MVP acceptance requirement.
- Model files: about 529 MB for Gemma 3 1B INT4 QAT plus 179 MB for EmbeddingGemma 300M, about 0.7 GB total. Keep about 1.5 GB free while downloading and verifying.
- Context: retain the selected model's 2,048-token budget. A larger-context variant would require a separate validated decision.
- Inference must work in airplane mode. No network calls after setup.
- Validate the LLM and embedder lifecycle/coexistence on the acceptance phone and keep generation responsive and cancellable. The previous 6 GB target and numeric memory budget are not mandatory acceptance thresholds; model reuse remains an implementation fact, not evidence of response caching.
- Thermal throttling and battery use are real risks on a mid-range device. Long generations must be cancellable and should not run in the background without a clear user action.
- Spanish and English quality must both be acceptable; the small agreed evaluation set covers both. No numeric latency or memory threshold substitutes for functional and quality acceptance.
- Model licenses must be compatible with the intended use. Gemma and EmbeddingGemma use the Gemma license; Qwen3 is Apache 2.0. Record the license in the model pack manifest.
- ObjectBox uses an ObjectBox Beta License. Review the exact version's terms before distributing the app or open-sourcing the repository.
- ObjectBox HNSW and the Kotlin lexical scorer still provide hybrid retrieval. Check expected source support on the agreed cases; defer exhaustive retrieval and scale benchmarks.
- The app must remain useful with no model pack. Notes-Only Mode is a first-class state, not an error.

## Open Technical Decisions

- Selected baseline: Gemma 3 1B IT INT4 QAT, EmbeddingGemma 300M, and the 2,048-token generation context remain in place. Alternative models, larger contexts, and CPU/GPU benchmark comparisons are later investigations unless a reproducible functional or quality blocker requires revisiting them.
- Whether a SQLite FTS5 sidecar is needed later for lexical scale or retrieval quality; the current full-corpus BM25-lite contract is explicit.
- HNSW parameters (`neighborsPerNode`, `indexingSearchCount`) and vector cache size.
- Chunking parameters (150-250 words, about 15% overlap) are fixed at version 1 by
  `note-chunking-and-index-state`; tune them with the bilingual evaluation set only by bumping
  `CHUNKER_VERSION` and rebuilding the index.
- Prompt templates and output caps, tuned for Spanish and English.
- Model hosting: no project-hosted pack. The LLM downloads from the official Hugging Face immutable
  revision and the embedding from the official versioned MediaPipe task, both with fully verified pins (see
  Integrations). Changing a pin is an explicit artifact action: pick a new immutable revision/version,
  re-download, and re-hash. The retired `model-packs-v1` GitHub release stays immutable as history.
- Single-module package boundaries and pinned Hilt/build versions are established in `ARCHITECTURE.md`; they are not open discovery decisions.
- Resolved by `note-editor-crud`: Markdown rendering uses an in-house renderer (no library), the
  delete undo window is 5 seconds with no trash screen, and autosave debounces for 500 ms with a
  documented process-death window.

## Implemented Embedding Adapter and Scheduling

MediaPipe tasks-text 1.2.2 wraps the pinned EmbeddingGemma artifact using `TextEmbedder.TextFormatContext`, `RETRIEVAL_DOCUMENT` with title/`DOCUMENT`, or `RETRIEVAL_QUERY` with `QUERY`. It returns 768 finite float values with `quantize=false` and `l2Normalize=false`; COSINE HNSW does not require a normalized stored vector. Native creation and calls run on one confined background executor. The 512-token budget uses a deterministic character heuristic, including bounded title/template; it is not the real tokenizer's measured count.

WorkManager performs installed-row/exact-pin/local-file-size preflight before the state-writing use case. It preserves `CHUNKED` on unavailable packs and never downloads. Saves enqueue unique per-note `REPLACE`; an embedding install enqueues one unique backlog `KEEP`, whose background dispatch sorts `CHUNKED`/`INDEXING` by updatedAt/id and limits 50. Dispatch awaits independent per-note `KEEP` operations; a retry remains owned by its note with three total transient attempts. No aggregate failure can be overwritten by a later success. Startup recovery, manual rebuild and lexical metadata remain later features.

The CCT backend remains excluded. Native initialization otherwise reaches `TasksStatsProtoLogger` and its missing `CCTDestination`. Public AGP 9.5.1 instrumentation (ALL scope, all app variants) substitutes only the existing factory call with `TasksStatsDummyLogger.create`; its invocation returns Dummy rather than Proto while the public factory continues returning `TasksStatsLogger`. Exact context/string/string method and invocation descriptors, public/static access, and exactly one replacement are fail-closed upgrade guards in `buildSrc` (ASM 9.9). Tests inspect the real pinned AAR; transformed bytes are recorded under `buildSrc/build/reports/mediapipe/`. This adds no app runtime dependency or upload backend.

Default unit/device tests never load/download a model. The explicit `thoughtsRealEmbedding=1` device gate alone uses the already provisioned pinned file for document/query finite-dimension and repeated-input cosine checks. Model pins and real device/revision evidence accompany the run; compatible physical bilingual/offline final acceptance remains separate.


The transformer factory is an abstract top-level class in `app/build.gradle.kts`, compiled against the already applied AGP classpath. Its Java visitor and real-AAR guard remain in `buildSrc`, which depends only on pinned ASM 9.9 and test-only JUnit/AAR. An AGP API dependency in `buildSrc` splits parent/child class identities (and can shadow the configured Kotlin API); do not introduce a second AGP plugin graph there. This location preserves public instrumentation integration while avoiding duplicate plugin loading.

## Implemented Semantic Retrieval (2026-11-15)

`hnsw-semantic-retrieval` turns the persisted index into the first real read path; no schema, annotation, dependency or model change was needed.

- `EmbeddingRepositoryImpl.nearestNeighbors` runs `embeddings.query(EmbeddingEntity_.vector.nearestNeighbors(queryVector, maxResults).and(EmbeddingEntity_.modelId.equal(EMBEDDING_MODEL_ID)))` and reads it with `Query.findWithScores()`. The resolved ObjectBox 5.4.2 artifact exposes `Property.nearestNeighbors(FloatArray, Int): PropertyQueryCondition<T>`, `QueryCondition.and(...)`, and `Query.findWithScores(): List<ObjectWithScore<T>>` with `get()`/`score`. The combined HNSW + equality condition works in practice: `HnswEmbeddingQueryTest` returns only the current model family, and an exact-match row from another family is excluded. `findWithScores()` rejects a query that also sets `order`, `filter` or `comparator`, so determinism comes from an explicit `(distance, chunkId)` sort instead.
- Scores are ObjectBox's raw COSINE distance: `0.0` for an identical vector and non-decreasing output. They are kept as `Double` distances rather than converted to similarities; the hybrid ranking stage converts them to `(1 - distance)` clamped to `0.0..1.0` when it fuses them.
- A malformed query never reaches ObjectBox: a non-positive limit, a vector that is not exactly 768 floats, or a non-finite value raises `IllegalArgumentException` inside the repository, and the same invariant in `EmbeddingSemanticRetriever` raises `EmbeddingUnavailableException` before any storage call.
- The candidate budget is `min(limit * 4, 50)` for accepted limits `1..20`, so one question can never trigger a full-table scan. `examinedCandidates` reports the raw neighbour count and `candidateLimitReached` reports budget consumption; there is no retry loop and no cached result.
- Post-filtering is deliberate: after the query, candidates whose chunk row is missing, whose note is missing, soft-deleted, or not `INDEXED` are dropped, so a search can return fewer than `limit` hits. `chunkId`-keyed deduplication and the `(distance, chunkId)` sort keep the output deterministic.
- `RealSemanticRetrievalDeviceTest` (`thoughtsRealRetrieval=1`) embeds a six-note Spanish/English fixture through the production `EmbedNoteUseCase` and searches through the production `SemanticRetriever`. On the emulator run (API 37, `sdk_gphone16k_x86_64`), both the English and Spanish launch-review questions returned the expected note and chunk at rank 0, with 6 examined candidates of a 12 budget, in about 2.6 s per query. Timings are contextual; ANN recall tuning, HNSW parameter sweeps and scale benchmarks remain deferred.

## Official Embedding Task Packaging Correction (2026-11-15)

The original raw TFLite pin cannot initialize MediaPipe's SentencePiece preprocessor: it contains no associated tokenizer and fails with an empty `ExternalFile`. The official `embedding_gemma.task` ZIP provides the required `sentencepiece.model` and manifest alongside **byte-identical weights**. It is now pinned as `TASK`, version `embeddinggemma-300m-task-v1`, at the explicit versioned source:

`https://storage.googleapis.com/mediapipe-models/text_embedder/embedding_gemma/int4int8/1/embedding_gemma.task`

The task has 183,816,181 bytes and SHA-256 `913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad`. Its `gemma.tflite` entry has 179,132,472 bytes and SHA-256 `ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a`, exactly the historical raw model pin. `sentencepiece.model` has 4,683,319 bytes and SHA-256 `d6daa52d93d7aad10e8388bd526c4e501d914b47177398d1d9621f1fe48438c7`. The 50-byte `manifest.pb` hashes to `c476161445720a7eb8e418927ad668e0dc6aa8945d6cf559adbd0b609241fe85`. The versioned `/1/` artifact was downloaded and independently hashed, matching the discovery `latest` copy; `latest` is not the production URL. No weights, LLM pin, runtime dependency, backend or schema changed. The family vector model id stays `embeddinggemma-300m`; manifest version follows the new pinned task version.

Existing raw-installed rows fail `matchesInstalled` and the worker preflight; setup downloads the new filename or hash-adopts an already provisioned task. The downloader's `AlreadyInstalled` fast path now requires matching full pin metadata, so old rows cannot bypass verified adoption of the new task file. Old raw files are left as historical local artifacts; no automatic destructive cleanup or schema migration occurs. Downgrading to the raw pin restores the tokenizer failure. The app continues enforcing local Gemma acceptance, HTTPS, exact size and SHA-256; the official tokenizer uses the same Gemma Terms of Use. No app inference download or remote manifest/update check is added.

This is a supporting packaging correction discovered by the mandatory real-model gate, replacing the earlier claim that the raw TFLite artifact alone is loadable. Existing accepted-feature evidence describes its original revision and remains untouched. New default, real-model and packaging evidence must target this task pin.

### Lexical Metadata Ownership

Lexical token counts, title sets, body lengths and corpus statistics exist only during each search. A completed nonempty corpus pass publishes lexical algorithm version 1 (including no-match searches), while empty/stopword queries and empty corpora leave the marker unchanged. It signals successful algorithm processing, not persisted statistics, complete library coverage, or READY. Publication preserves other fields and never lowers a newer lexical version. Chunking, embedding and lexical publication now use `IndexManifestRepository.update`, which reads/transforms/writes inside one transaction; equal transforms do not write or emit, and observer invalidation follows commit. Existing whole-row `upsert` remains for explicit replacement/fixtures.

## Implemented Ask UI Boundary (2026-11-16)

`ask-ai-chat-ui` adds the single-exchange UI and domain stream port, not the retrieval/prompt/runtime
integration. The production default returns a typed unavailable failure, localized by the UI,
without loading a model, retrieving notes or writing data. Controlled debug-only streams verify
streaming, Stop, replacement, clear, explicit navigation exits, recreation and language snapshots.
The successor `ask-ai-grounded-answer` owns hybrid retrieval, strict prompts, insufficient-context
judgment and source disclosure. Saving still belongs to `save-answer-as-note`.

## Implemented Grounded Ask Boundary

Production resolves `LlmAskAnswerGenerator` through `InferenceModule` and the domain-only
`AiEntryPoint`. The existing `LlmEngine` retains its single executor/CPU lifecycle, fresh conversation,
pack guards and cancellation. No runtime dependency, model pin, manifest, schema or retrieval weight changes.

Before model invocation, the generator batch-reads candidate notes/chunks, validates current active
CHUNKED/INDEXED state and chunk identity/version/text/offset/hash, then freezes text/title/id snapshots.
The `ask-v1` prompt JSON-escapes untrusted note titles/text/questions and requires only explicit supplied
facts, the captured language and exact localized refusal when the fact is absent. Every rendered
instruction, question and context field counts against `ceil(chars/4)` within 2,048 estimated tokens
including 512 reserved output tokens. Skip whole non-fitting chunks; never truncate the question.
An oversized base question fails before retrieval. No usable context bypasses the LLM entirely.

Completed sources identify context actually supplied to the model, grouped by first retained note rank;
they do not prove every model sentence is supported. A matching exact refusal removes claimed sources.
The existing Ask exchange publishes sources collapsed, supports safe current-note opening, and clears
all metadata on stop/error/clear/replacement/navigation. No saved note or persisted Ask history is added.
Real bilingual quality and final physical-phone airplane-mode acceptance remain evidence requirements.

## Authorized Pipeline and Generation Qualification Boundary (2026-11-17)

The owner split engineering integration into `ask-ai-answer-pipeline`. Its current real DI/engine,
validated bounded context, deterministic no-context path and source/request-language lifecycle can
be independently reviewed while actual output quality remains blocked. Supplied context sources
are not verified model citations. Save depends on accepted pipeline; Offline checks real local
execution and zero AI network requests, not semantic fidelity.

A later `generation-model-qualification` task uses the same app/runtime interfaces and agreed
bilingual fixtures, current pins as control, and a small bounded evaluation if another configuration
is needed. It must integrate and verify one production choice, including artifact/license/template,
setup/download/runtime implications; no multi-model product UI or embedding/index swap is assumed.
It depends on engineering slices, not the semantic blockers it resolves, avoiding a dependency
cycle. Original grounding and summary-language features remain independently gated; final physical
MVP acceptance explicitly includes grounding and qualification. Existing failures are not reclassified
as successful real output. See the new pipeline spec and feature_list dependency graph.

Pipeline cleanup removes the exploratory protocol matrix and debug direct-engine entrypoint while
retaining the original opt-in real semantic assertions and actual native-boundary observer. Release
observer bytecode has no callback/content field. Archived synthetic diagnostics remain evidence of
failed quality. Competing source-open requests now use a dedicated lookup token; JVM regression
covers a cancelled earlier lookup completing before the later selection and otherwise navigating wrong.

## Settings index controls implemented (2026-11-17)

Normal manual rebuilding now executes the existing chunk and embedding stages directly in an
application-owned, single-flight finite batch. A shared stage mutex coordinates that sequence
with automatic editor chunks and WorkManager embeddings, releasing between notes without
locking note saves. This manual operation covers libraries larger than the backlog discovery
cap. It uses embedding-only installed-pin/file-size preflight; it neither loads an LLM nor
downloads models. Settings observation exposes aggregate note states, both pinned pack rows,
activity/full-rebuild times, progress and localized retry/setup/cancel controls without inference.
SAF backup launch and result delivery guard against a concurrent manual run.

Snapshot revision checks and existing CAS/chunk identity safeguards preserve edits/deletions;
title-only edits remain STALE because embedding input includes the title. No lexical marker
is manufactured. Only complete unchanged nonempty success updates lastFullIndexAt atomically
while retaining all other fields. The run is process-local: startup/process-kill resume and
corruption/storage-full recovery are still owned by index-rebuild-and-resilience. This engineering
operation makes no claim about grounded answer or output-language quality.

## Offline inference verification (2026-11-18)

App-owned HTTP remains confined to explicit model download via ModelPackHttpClient. A debug-only attempt observer runs before HttpURLConnection access; release is a no-op with no capture state. Default architecture/positive-negative HTTP tests guard this boundary and the existing MediaPipe CCT/logger exclusions remain intact.

scripts/verify-offline-inference.ps1 is an opt-in host runner with explicit serial/modes/log directory, verified airplane/WiFi/data/default-network state and finally restoration. It runs disposable instrumented processes. An explicitly opted-in x86_64 NDK task packages a seccomp JNI library only in androidTest, never the app debug/release APK and never required by default build tasks. The filter is irreversible per process, requires TSYNC success and positive controls; the runner distinguishes expected SIGSYS from ordinary crashes and rejects skipped/unexecuted real modes. Review the spec for exact invocation/build options and PROGRESS for raw evidence.

The audited guard covers native Internet calls and inherited socket descriptors, with only a protected connected logdw descriptor allowance. SecureRandom/UUID platform prewarm avoids late local entropy initialization, without warming AI runtimes. This is bounded proof for the actual x86_64 runtimes/dependency graph and test window, not protection against arbitrary unreviewed Binder brokers or all future Android code. Source/dependency checks complement rather than replace actual real-runtime proof. Semantics, output language and final physical-phone acceptance remain separate gates.
## Implemented recovery (2026-11-19)

Index startup/import/install recovery is finite and local. It verifies installed pack size/checksum, audits derived chunk/vector coverage and pinned versions, and repairs current note snapshots using existing serialized stages. Explicit rebuild intent is durable across process death and cleared by explicit cancellation or successful completion. Storage failures, including failure-marker writes, are contained; recovery succeeds after space becomes available. An unreadable primary database, arbitrary native index-file corruption, and hardware failures remain outside derived-row repair. Real-model factual/language qualification remains a separate unresolved gate.

## Bounded generation qualification branch findings

No candidate was selected; productionpins/runtime remain unchanged. Working-branch summary-v3 separates JSON data/instructions and measures escaped input budgets before word-boundary-safe mapping. Retry captures rendered UI language at execution. These mechanical repairs are self-verified only; failed model semantics and original feature acceptance remain unresolved. Detailed bounded matrix: docs/artifacts/generation-model-qualification/evaluation.md.

## Pending same-language qualification and explicit language setting (2026-11-20)

Owner-approved clarification,2026-11-20; requirements pending implementation, not acceptance:
- Keep English and Spanish UI/resources. Settings offers exactly English and Español, persisted independently of the device language; English is the first-launch default. No automatic device-language following.
- The selected app language controls UI and each new AI execution, including Retry. In-flight requests and existing drafts retain their initial language snapshot. Changing language does not translate stored notes.
- Retain every note in Ask retrieval; no language detection, language metadata, automatic exclusion or per-note warning dialog. Ask and Transform show discreet persistent localized guidance: use notes (and Ask questions) in the selected language; other languages may reduce accuracy. No dismiss checkbox is needed.
- Required quality is same-language English notes/questions/output and same-language Spanish notes/questions/output. Translation, cross-language retrieval and mixed-language selections remain usable on a best-effort basis, without a quality guarantee. This does not waive fidelity, source isolation, correct counts, supported answers or contextual refusal within the supported contract.
- Gemma4 E2B is the owner-selected production integration target, not yet an accepted/integrated model. Retain Gemma3/Qwen/Gemma4 prior failures and raw outputs as historical evidence, especially cross-language failures. No further model comparison is planned. The current compiled Gemma3 pin remains until verified Gemma4 integration passes.
- Revalidate Spanish-to-Spanish and English-to-English summaries/Ask with semantically equivalent facts, source coverage, absent-entity/count questions and long/related/unrelated inputs. Declare localized fixture text and expected facts before running; do not overwrite earlier fixtures or certify the new cases from old outputs.
Gemma4 standard artifact evidence is recorded in docs/artifacts/generation-model-qualification/. Its measured model footprint supersedes original Gemma3 size estimates only after integration; update setup storage/download/license copy from verified bytes, not the old0.7GB assumption. Existing embedding/index stack stays unchanged.

## Current integrated generation configuration (2026-11-21)

Gemma4 E2B IT standard artifact is integrated in the feature branch with immutable official source, exact2,588,147,712bytes/SHA256181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c and Apache License2.0. EmbeddingGemma183,816,181bytes and its Gemma Terms acceptance remain unchanged. Runtime staysLiteRT-LM0.19.1CPU; generation uses deterministictemperature0 and source-isolatedsummary-v3 JSON/budget/word-boundary handling. Prior no-selection/size/hosting claims above describe historical stages and are superseded for current integration.

The new frozen same-language-v1 physical candidate and actualproduction-Hilt outputs pass individually reviewedEN/ES facts, contextual refusal and S1-S4source isolation. Old cross-language failures are retained as best-effort limitations; no translation or mixed-language guarantee is inferred. Final independent acceptance, downstream explicit Settings language/guidance, original language/grounding revalidation and final physical MVP gate remain separate.

Combined installed bytes2,771,963,893 (~2.77GB decimal). The6GBfree advisory covers normal partial-to-final rename plus worst-case simultaneous LLMpartial/tmp copy, embedding and64MiBmargin (~5.43GB). Runtime storage preflight remains remainingbytes+64MiB, not a new mandatory6GBthreshold. Existing old-model metadata safely fails pin matching; startup verification/setup can adopt a matching newfinal file by size/hash or expose re-download, without deleting personal notes or the historical model file.