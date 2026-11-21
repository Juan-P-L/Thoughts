# Domain Model

## Scope and Implementation Baseline

The 2026-11-12 MVP revision includes Summarize and the existing Ask AI question/answer flow. Other Transform presets and the dedicated Generate note action are deferred and must have no MVP controls. Existing enum values and stored provenance remain valid; this scope decision does not require deleting historical data or changing the schema. The original summarize baseline was accepted before this revision; the current source-isolated v2 generator implements per-source formatting. Per-execution language refresh remains a separate unfinished feature. Real-model bilingual semantic quality still requires the physical MVP acceptance review.

## Core Concepts

### Note
The user's primary content unit. Fields: `id`, `title`, `bodyMarkdown`, `origin` (`USER` or `AI`), `createdAt`, `updatedAt`, `deletedAt`, `indexState`, and optional `aiResultId`.

### Tag
A free-form label attached to notes. Tag names are unique case-insensitively per device. Tags are the only organization mechanism in the MVP.

Adding, changing or removing a tag changes only the NoteTag relation (or the Tag row); it never changes `Note.updatedAt`, `Note.indexState` or note list order. The Notes list can be filtered by one or more tags, and multiple selected tags combine with AND: a note is shown only when it has every selected tag. Only tags attached to at least one active note are offered as filters, and a tag that stops being used stops being offered.

### NoteTag
Join between Note and Tag. A note can have many tags; a tag can be used by many notes.

### Chunk
A contiguous fragment of a Note used for retrieval. Fields: `id`, `noteId`, `ordinal`, `text`, `startOffset`, `endOffset`, `contentHash`, `indexVersion`. Chunks are disposable and rebuilt from the note.

### Embedding
The vector representation of a Chunk for a specific embedding model. Fields: `chunkId`, `modelId`, `dimensions` (768 for EmbeddingGemma 300M in the MVP), `vector`, `createdAt`.

### Model Pack
A versioned bundle for one model role: `LLM` or `EMBEDDING`. Fields: `role`, `runtime` (`LITERT_LM` or `MEDIAPIPE_TEXT`), `format` (`LITERTLM`, `TFLITE`, or legacy `TASK`), `version`, `fileName`, `sizeBytes`, `sha256`, `sourceUrl`, `license`, `installedAt`, `state`. Production ships one `LITERTLM` LLM pack and one `TFLITE` embedding pack; `TASK` remains readable for historical rows and test fixtures.

### AI Readiness
The capability-aware state derived from the model-pack rows and the index. Product-level states are `NOTES_ONLY`, `DEGRADED`, and `READY`; each capability (`TRANSFORM`, `ASK`) has its own `isReady` flag and ordered blockers (`LANGUAGE_PACK`, `EMBEDDING_PACK`, `INDEX`).

### AI Job
One user-triggered AI operation. Fields: `id`, `action` (`SUMMARIZE`, `PRESET`, `GENERATE`, `ASK`), `scope` (`SELECTION` or `LIBRARY`), `sourceNoteIds`, `presetId`, `userPrompt`, `llmModelVersion`, `embeddingModelVersion`, `promptTemplateVersion`, `createdAt`, `state`, `error`. The Transform picker hands the ephemeral selected ids and preset id to the prompt session, which snapshots them into a `SUMMARIZE`/`SELECTION` job (`presetId = "summarize"`, `promptTemplateVersion = "summary-v2"`) only after resolving active, non-blank source notes. Other presets create no job in this slice.

### AI Result
The output of an AI Job. Fields: `id`, `jobId`, `contentMarkdown`, `createdAt`, `savedNoteId`, `completedAt`. An AI Result is not a Note until the user saves it. Streaming and edits stay in memory: the AI Result row is created only when the user saves the accepted Markdown.

### AI Source
A reference from an AI Result to the Note and optional Chunk that supported it. Fields: `resultId`, `noteId`, `chunkId`, `rank`, `excerpt`, `noteTitleSnapshot`. Summarize writes one source per retained note in selection order with `chunkId = null`, the note title snapshot, and a 200-character whitespace-collapsed excerpt of the note body used for the prompt.

### Generated Note
A Note with `origin = AI`, created from an accepted AI Result. Its provenance is stored as AI Sources so it remains traceable even if a source note is later deleted.

### Ask Session
The in-memory state of an Ask AI conversation. It holds the current question, streamed answer, and retrieved sources. It is not persisted; only an answer can be saved as a Generated Note.

### Index Manifest
Metadata about the current index: `embeddingModelId`, `chunkingVersion`, `lexicalScorerVersion`, `hnswIndexVersion`, `lastFullIndexAt`, `lastIndexedNoteAt`.

### App Settings
Local preferences: onboarding completion, AI setup state, theme mode, UI language override, last export time.

## Relationships

- A Note has zero or more Chunks. A Chunk belongs to exactly one Note.
- A Chunk has exactly one Embedding per embedding model version.
- A Note has zero or more Tags through NoteTag.
- An AI Job targets one or more Source Notes (selection scope) or the whole Library (Ask AI).
- An AI Result belongs to one AI Job and has zero or more AI Sources.
- A Generated Note is created from one AI Result and keeps provenance links to the AI Sources.
- A Model Pack is independent of notes; it is referenced by AI Readiness and AI Jobs.
- An Ask Session is ephemeral and is owned by the UI state, not by the database.

## States and Lifecycles

### Note State
- `Active`: visible in the Library.
- `Deleted`: soft-deleted during the undo window; hidden from lists and retrieval.
- Purged: permanently removed after the undo window.
- Generated Note flow: `Draft` (AI Result preview) -> `Saved` (Active Note) or `Discarded`.

Rules:
- Saving a Generated Note creates a normal Note with `origin = AI`, snapshots the source titles, and stores AI Sources.
- Editing a Saved Generated Note keeps `origin = AI` and its provenance.
- Deleting a source note does not delete generated notes. The provenance entry becomes "source deleted" using the title snapshot.
- Deleting a note removes its chunks and embeddings transactionally.

### Index State
- `NOT_INDEXED`: no current chunks for the note. A blank body, a new note, or an imported note starts here.
- `STALE`: the note content changed after indexing; stored chunks may be old. The editor writes this on a non-blank save.
- `INDEXING`: an indexing pass is in progress. The chunk stage writes it before chunking; the later embedding stage reuses it.
- `CHUNKED`: chunks, character offsets, content hashes, and the chunking version are current. Embeddings are pending; valid chunks are already eligible for model-free lexical retrieval. Semantic retrieval still requires `INDEXED`.
- `INDEXED`: chunks and embeddings are current; lexical metadata is computed on demand. Only the embedding pipeline may write it.
- `FAILED`: the last indexing attempt failed; retry is available later.

Rules:
- Creating or editing a note marks it `STALE` (or `NOT_INDEXED` when the body is blank) and schedules a reindex pass for that note.
- The chunk stage moves `STALE -> INDEXING -> CHUNKED`, or clears chunks and ends at `NOT_INDEXED` for a blank body. It never writes `INDEXED`; that transition belongs to the later embedding stage.
- Chunking is deterministic. Paragraphs end at a blank or whitespace-only line. Paragraphs over 250 words split after `.`/`!`/`?` followed by whitespace or at a line break; an oversized sentence splits at the word boundary before the 250-word cap. Chunks target 150-250 words, pack whole paragraph/sentence units, and overlap the previous chunk by about 15%. Chunk text is exactly `bodyMarkdown.substring(startOffset, endOffset)` (UTF-16 indices); `contentHash` is lowercase hex SHA-256 of the UTF-8 chunk text; ordinals start at 0; `indexVersion` and `chunkingVersion` are 1.
- Reindexing a note replaces its chunks and embeddings atomically; it never mixes versions. The old set is deleted before the replacement is written in one transaction.
- Index-state writes use a body-guarded compare-and-set. If the user saves a different body during a pass, the pass cannot mark the snapshot `CHUNKED`; the editor's `STALE` state wins and the editor-scheduled pass handles the new body.
- A failed pass sets `FAILED` only while the body is still current. A finite startup/import/model-install recovery pass retries pending notes once per external trigger; persistent failure waits for a later trigger or explicit Reindex.
- Importing notes marks them `NOT_INDEXED` and requests a finite asynchronous recovery pass after import; no edit is required.
- The Index Manifest records `chunkingVersion = 1` and `lastIndexedNoteAt` after a successful chunk write. Preserved `embeddingModelId = ""`, `lexicalScorerVersion = 0`, and `hnswIndexVersion = 0` explicitly mean embeddings or successful lexical algorithm processing are pending. Changing the embedding model or chunking version forces a full rebuild.
- The index is disposable: deleting it never deletes notes.

### Model Pack State
- `ABSENT`: not downloaded.
- `DOWNLOADING`: download in progress, resumable.
- `VERIFYING`: checksum and size validation.
- `INSTALLED`: ready to load.
- `CORRUPT`: validation failed; the pack must be downloaded again.
- `FAILED`: download or install failed; retry is available.

Rules:
- Only an `INSTALLED` pack row is usable. `ABSENT`, `CORRUPT`, and `FAILED` rows are not. The first row per role wins; a missing row and an unknown role are tolerated.
- Transform readiness is exactly the language pack being usable. It never depends on the embedding pack or the index. Ask readiness requires both packs to be usable and a usable index: the manifest exists with a non-blank `embeddingModelId` and `hnswIndexVersion > 0`.
- `NOTES_ONLY` applies when no usable pack is installed. `DEGRADED` applies when at least one pack is installed but not every capability is ready. `READY` applies only when both capabilities are ready.
- Replacing the LLM pack does not require reindexing. Replacing the embedding pack does.
- The app never loads a pack whose size or SHA-256 does not match the manifest. The engine warm-up handshake compares every installed row field against the compiled pin before the future loader may use it.
- Before the first download, the setup screen states that the LLM pack uses Apache License 2.0 and that the Gemma Terms apply to EmbeddingGemma, shows the verbatim Gemma notice sentence, a link to the Gemma Terms of Use, and an explicit acceptance checkbox. Acceptance is persisted locally before the session starts; checking the box alone persists nothing. The notice, the Apache 2.0 licence text, and the Gemma terms live in `model-packs/`.
- The pinned manifest is compile-time; there is no remote manifest fetch, update check, or version negotiation. Production pins point at official immutable sources: Gemma 4 E2B IT at Hugging Face revision `2e12bfd869b2962984f97a1f2a26807316d534cc` and the EmbeddingGemma task at the versioned MediaPipe path; each role's `sourceUrl`, `sha256`, and `sizeBytes` come from the verified bytes of that source. A synthetic blank or partially pinned entry fails closed as `NotConfigured`, sends no request, and writes no row; production being configured does not weaken that validation. Changing a pin is an explicit artifact action: re-download from a new immutable revision or versioned path, re-verify size/SHA-256, and update the pin; the project does not mirror the packs in its own release.
- Downloads land in app-private `models/<fileName>.part`; `models/<fileName>` is created only after the exact byte length and lowercase SHA-256 match. The partial length is the resume source of truth. Resume sends `Range: bytes=<n>-` and requires a `206` whose `Content-Range` start equals the partial length and whose total equals the pinned size. A server that ignores Range (`200`) truncates the partial and rewrites it from zero.
- Storage preflight blocks before any network call when usable app-private space is below the remaining bytes plus a 64 MiB safety margin; a complete partial may verify with no extra space. A blocked preflight leaves the persisted row unchanged.
- Size mismatch, byte overshoot, a server total different from the pinned size, and SHA-256 mismatch are `CORRUPT`; the partial is deleted so the next session restarts from zero. Exhausted transient retries (network errors, timeouts, `408`, `429`, `5xx`) or a fatal HTTP error are `FAILED` and keep the partial for a later resume. Transient failures are retried with backoff before failing.
- Cancellation keeps the partial, emits `Cancelled`, and persists `ABSENT` unless a valid installed file still exists; the caller's cancellation is rethrown. There is no WorkManager, foreground service, or notification: the caller owns the coroutine lifecycle, and a process kill is recovered by resuming from the partial on the next call.
- A final file left without an `INSTALLED` row is hashed before use: a match adopts it, a mismatch deletes it and starts a fresh download. `verifyInstalled` is the explicit full SHA-256 re-check for a sideloaded or suspicious final file.
- Download state changes never touch notes, the index, or the ObjectBox schema; failures are confined to the `ModelPack` row.

### AI Job State
- `QUEUED`: accepted but not started.
- `RETRIEVING`: only for Ask AI; hybrid retrieval is running.
- `GENERATING`: the model is producing output.
- `STREAMING`: output is being delivered to the UI.
- `COMPLETED`: the full result is available.
- `CANCELLED`: the user stopped the job; partial output is discarded.
- `FAILED`: an error occurred; the user can retry.

Rules:
- Only one AI Job runs at a time on the device.
- A job reads a snapshot of its source notes at start. Later edits do not change the running job.
- Each new execution, including Retry after stop/failure, captures the current UI language. A running execution and an existing draft retain their original language. Source and language snapshots belong to that execution; a new request must not silently inherit the previous execution's language.
- Cancelling stops generation and discards the partial AI Result. A stopped/back/cleared summarize session marks its job `CANCELLED` and writes no result.
- If the app is killed, the job is marked `FAILED` on next launch; no AI Result is saved. The summarize prompt applies this cleanup with `failIncompleteJobs(now, "interrupted")` before creating its new job; only `QUEUED`/`RETRIEVING`/`GENERATING`/`STREAMING` rows are affected, and no interrupted result is resumed.
- A summarize job becomes `STREAMING` on the first delta, `COMPLETED` when the full Markdown arrives, and `FAILED` for engine or generation failures. The visible preview stays in memory until save.

### Ask Session State
- `IDLE` -> `RETRIEVING` -> `GENERATING` -> `ANSWERED`, with `CANCELLED` and `FAILED` as terminal states.
- Starting a new question replaces the previous exchange in the session.
- Leaving the Ask AI screen discards the session.

### AI Readiness
- `NOTES_ONLY`: no usable model pack. Notes features work; AI entry points are disabled with a setup call to action.
- `READY`: both capabilities are ready. All AI actions are enabled. The embedding pipeline writes the index markers after a successful note pass, making this reachable in production.
- `DEGRADED`: at least one pack is usable but some capability is blocked. Transform can be ready while Ask is blocked, or both can be blocked; notes remain usable and the blocked surface explains what is missing.

Capability matrix:

| Condition | Product | Transform | Ask |
| --- | --- | --- | --- |
| No usable pack | `NOTES_ONLY` | blocked by `LANGUAGE_PACK` | blocked by `LANGUAGE_PACK`, `EMBEDDING_PACK`, `INDEX` |
| Language pack only | `DEGRADED` | ready | blocked by `EMBEDDING_PACK`, `INDEX` |
| Both packs, index not usable | `DEGRADED` | ready | blocked by `INDEX` |
| Both packs, index usable | `READY` | ready | ready |

### Engine Warm-Up
- `COLD`: no handshake has run in this process.
- `WARMING`: the process-wide handshake is validating the required installed pack rows.
- `WARM`: every required row is `INSTALLED` and matches its compiled pin.
- `FAILED(NOT_INSTALLED)`: a required row is missing or not installed.
- `FAILED(STALE_PACK)`: an installed row does not match the compiled pin (role, runtime, format, version, file name, size, SHA-256, source URL, or license).
- The phase is transient and process-scoped. Transform prepares with the language pack; Ask prepares with both packs. `prepare()` is idempotent and single-flight; a second visit does not rerun the handshake, and a failed handshake can be retried after the pack is repaired. The AI action stays disabled until `WARM`, so the warming state is visible before the first action.
- This slice performs no model load. The future loader replaces the implementation behind the same port and keeps the same visible phases.

### License Acceptance
- A local DataStore preference records the acceptance timestamp in `ai_setup.preferences_pb` under `gemma_terms_accepted_at`.
- Acceptance is required before the first download by both the button state and the ViewModel command. It survives navigation and process restart; it is cleared only by uninstall or clearing app data.
- The notice sentence is non-translatable and byte-exact; the link opens the platform browser. A device with no browser handler must not crash the screen.

## Important Scenarios

### Capture and Index
The user creates a note. The app saves the note and its tags, marks the index `STALE` (or `NOT_INDEXED` for a blank body), and schedules a reindex pass for that note. The chunk stage writes `INDEXING`, stores deterministic chunks with offsets and hashes, becomes `CHUNKED`, and records the chunking version. Embeddings and lexical metadata are added later by the embedding stage, which alone marks the note `INDEXED`. The UI shows a subtle index state, not a blocking spinner.

### Organize and Filter by Tags
The user opens a saved note, types a tag name and submits it; the app resolves the name case-insensitively, reuses an existing tag if present, and attaches it to the note. Removing a tag detaches only that note; the tag row is kept. The Notes list shows tags on cards and offers the tags used by active notes as filters. Selecting several filters narrows the list to notes that have all of them (AND). Unused filters are cleared automatically, and the filter selection lives for the current app process only: activity recreation and in-app navigation keep it, a process restart starts unfiltered.

### Select Notes for Transform
The user opens Transform and sees every active note, independent of the Notes tab's search and tag filters. Tapping a row or its checkbox toggles that note; Select all and Deselect all act on the rendered list, and a note soft-deleted or purged by any writer disappears from the list and the selection. In the revised MVP, Summarize is the only action; no other preset or free-form Generate note controls are offered. Selection and count behavior remain unchanged. The implementation retains selection in the Transform entry ViewModel across tab switches, prompt push/pop, and activity recreation, resets it on process death, and hands off source ids in rendered order plus a stable preset id. The summarize-only picker removes the deferred controls and always hands off `presetId = "summarize"`; stable historical route identifiers remain readable.

### Summarize a Selection

Revised MVP contract: use only the selected source content and return one separate section per source for every multi-note selection. Related and unrelated selections follow the same format. Do not reject input for lacking a common topic, invent relationships, or merge away source identity during long-input processing. The existing missing/deleted/blank-source rules below still apply. Each new execution uses the current UI language; an in-flight result or existing draft is not translated after a language change.

Current implementation (source-isolated summary-v2; locale capture unchanged):
The user selects one or more notes and chooses Summarize. The prompt route keeps the typed ids/preset; the session loads each id, keeps only active notes with non-blank bodies (otherwise it shows a missing/no-content state and starts no job), fails any leftover incomplete AI job, and creates a `SUMMARIZE`/`SELECTION` job. It builds a grounded prompt in the UI language, streams through LiteRT-LM into an in-memory editable Markdown preview, and shows Stop while running. Each retained source is processed sequentially and independently. An oversized note is segmented and mapped/reduced only within itself; no model request contains two sources. Final bodies stream beneath application-owned ordinal/title sections for multi-note input. The complete normalized stream becomes one result; any later-source failure clears the draft instead of completing an earlier-only result. Rendered requests are bounded and unfit reductions fail explicitly without dropping sources or partials. Completion makes the preview editable and enables Save as Note / Discard. Saving writes one AI Result, one AI Source per retained source note in rank order, and one active `origin = AI` Note with `aiResultId` and `indexState = STALE` in a single transaction, then schedules indexing. Stopping, back or leaving discards the partial in memory and marks the job `CANCELLED`; Discard creates nothing and leaves the Library unchanged. Non-Summarize presets show a localized not-available state without creating a job; an unknown preset id falls back to Summarize.

### Transform Preset
Deferred beyond the MVP: Key insights, Action items, and Timeline. Remove their controls rather than presenting unavailable actions. Existing model/persistence identifiers can remain for compatibility.

### Generate a New Note
The dedicated action with an optional user instruction is deferred beyond the MVP and has no MVP control. Saving an edited summary or Ask AI answer as a Generated Note remains included with the existing origin and provenance rules.

### Ask AI Across the Library
The user asks a question. The app retrieves chunks with hybrid search, builds a context block with note titles and IDs, and streams a grounded answer. Sources are hidden by default and expandable. If no chunk passes the relevance threshold, the app returns a fixed "insufficient information" answer without calling the model. The user may save the answer as a note.

### Set Up AI Models
The user reaches AI setup from Settings or from the Transform/Ask AI gate, sees the readiness state and both capability rows, the total remaining size, the storage hint, both pack versions, and the Gemma notice/link. The user accepts the terms and starts one session. The session downloads the language pack first, then the embedding pack only if the language pack installed, and the application-scoped coordinator lets the user leave the screen while it runs. The engine preflights app-private storage, writes a resumable partial file, reports progress and retries, verifies the exact size and SHA-256, and installs the verified file atomically. Each ready capability then runs a one-time engine handshake; Transform's action stays disabled until it reaches `Warm`. If the download fails or is cancelled, the user can retry or continue in Notes-Only Mode; notes are never blocked by model setup.

### Import
The user imports a versioned ZIP bundle through the Storage Access Framework. The app validates the archive and all required relationships before a single database transaction, then upserts records by their same-device IDs while preserving unrelated local records. Notes, tags, note-tag links, timestamps, AI jobs/results and AI source snapshots are restored. Chunks and embeddings are disposable and omitted; imported notes are marked `NOT_INDEXED` for the indexer to process, the old index manifest is cleared, and source chunk IDs are cleared while source excerpts/title snapshots remain readable if a source note is unavailable. Invalid archives make no database changes. The archive is a user-managed plain ZIP; encryption and cross-device ID reconciliation are not part of this feature.

## Edge Cases

- A note is empty or contains only whitespace: it is saved but not indexed for retrieval until it has content; the title falls back to "Untitled".
- A note is longer than the model context: Summarize uses bounded long-input processing; a multi-note summary must retain separate source sections through intermediate and final output. Ask AI retrieves only the most relevant chunks. The v2 generator keeps source identity in application-owned headings and never combines distinct sources in a model request.
- A tag name differs only by case: it resolves to the existing tag.
- A tag is renamed or deleted: note associations follow the rename; deletion removes the association, not the notes.
- A note selected on Transform is soft-deleted or purged elsewhere: the observation flow removes it from the list and the selection, and the count and action update.
- A tag filter selection stops matching active notes (last link removed or note deleted): the tag is dropped from the filter row and from the selection; if no filter remains, all active notes are shown.
- A note has more tags than the card shows: the card shows up to three and a `+N` label; the editor shows the full set.
- A note is edited while an AI Job runs: the job keeps its snapshot; the result is still valid for that snapshot and is marked with the snapshot time.
- A source note is deleted after a Generated Note is saved: the generated note remains; the generated note keeps its rank-ordered title snapshots and excerpts.
- A selected note is deleted or blank when the summarize prompt loads: missing/deleted ids are dropped; if at least one non-blank note remains it is summarized, otherwise the screen says the notes are unavailable or have no text, starts no job and offers Back. No out-of-range or stale id is sent to the model.
- The process dies during summarize generation: the next prompt session marks the non-terminal job `FAILED`; no interrupted result is resumed or saved.
- The on-device engine is missing, stale or fails to initialize/generate: the prompt shows an engine/generation error with `Try again` and (for engine failures) `Open AI setup`; no AI Result or Note is created and the job becomes `FAILED`.
- A selection exceeds the prompt budget: each oversized note is segmented/mapped/reduced independently, and each source's final body streams under its own app-owned heading; cancellation stops later groups, and every retained note still gets provenance at save time.
- Storage is nearly full during download or indexing: the app blocks the operation, explains the required space, and offers cleanup or retry. The download preflight uses   the remaining bytes plus a 64 MiB margin, leaves the persisted row unchanged, and writes no body
  bytes when blocked; pre-preflight housekeeping can still delete a stale partial or unverified final.
- The process is killed during download: the partial file remains and the next download session resumes from its length with `Range`. Background progress while the app is gone is not part of this slice.
- The process is killed during indexing: the next process audits persisted notes and rebuilds unfinished or damaged derived data. Explicit full-run intent survives interruption; explicit Cancel clears that intent.
- The server ignores `Range` or the hosted bytes change: a `200` response rewrites the partial from zero, and a changed server object is caught by the final SHA-256 and deleted as `CORRUPT` (no ETag/If-Range). This is safe but can force a full re-download.
- A synthetic pinned manifest entry is blank or partially filled: `download` reports `NotConfigured`, sends no request, and never invents a URL or digest. Production entries are fully pinned.
- A final model file exists without a matching `INSTALLED` row: it is hashed and adopted on a match; a mismatch is deleted before a fresh download.
- The model pack is corrupt: it is marked `CORRUPT`, AI Readiness becomes `NOTES_ONLY` or `DEGRADED` depending on whether the other pack is usable, and the user is offered a re-download. The capability row says "needs a re-download" rather than only naming the missing pack.
- An installed row does not match the compiled pin: the engine handshake fails `STALE_PACK`, the AI action stays disabled, and the gate offers both a retry and the setup route the user can use to re-download.
- A download is cancelled: the session stops, the partial file is kept, the row returns to not downloaded, and `Try again` resumes from the partial.
- The process is killed during a setup session: background progress stops, the partial survives, and the next session resumes with `Range`; acceptance survives.
- The setup screen is left while downloading: the application-scoped session keeps running and its progress is visible when the screen is reopened; only a process kill cancels it.
- The device has no browser handler for the Gemma terms link: the link action fails silently and the notice sentence still contains the URL; the screen does not crash.
- The embedding model changes: the entire index is rebuilt; notes remain available during the rebuild.
- The user switches the UI language: stored notes, existing drafts, and running generations retain their content/language; every new execution, including Retry, uses the current UI language. Repeated valid output is acceptable; stale-language output requires checking session state, snapshots, and the actual generation request before diagnosing caching.
- The device has no network on first launch: Notes-Only Mode works; model setup explains that a one-time connection is required.
- The device is in airplane mode after setup: all notes and AI actions work; the app never attempts a network call.

## Embedding Stage (2026-11-15)

After chunking, a unique per-note WorkManager request validates the installed embedding pack and local pinned-size file before mutating the note. Missing/mismatched packs leave `CHUNKED` available for the post-install backlog. A valid pass uses `CHUNKED | INDEXING | FAILED -> INDEXING -> INDEXED`, with body-guarded state writes and a chunk-set recheck before persistence. Each chunk gets one 768-dimensional finite float vector from document formatting with the note title. Query formatting omits the title. A deterministic estimate, including title/template, bounds input to 512 tokens; truncation preserves code points and word boundaries.

`INDEXED` means current chunks and embeddings, not completed lexical indexing: `lexicalScorerVersion` is preserved because lexical retrieval owns its on-demand marker. Only after vectors are stored does the pipeline publish the pinned `embeddingModelId` and positive `hnswIndexVersion`, making capability-aware `READY` reachable without changing the readiness rules. `lastFullIndexAt` stays reserved for rebuild. Cancellation leaves `INDEXING` and propagates; subsequent scheduled work accepts it. Transient per-note failures resume from `FAILED`, with three total attempts. The finite install backlog dispatches all `CHUNKED`/`INDEXING` notes oldest-first and keeps existing per-note retries; it preserves per-note retry chains. Startup recovery separately audits current derived rows and versions.

## Semantic Retrieval Stage (2026-11-15)

Ask AI can now match a question to stored chunks, but nothing ranks, deduplicates by note, thresholds or answers yet. One search embeds the question once with query formatting (no title) and asks the HNSW index for a bounded candidate set: `min(limit * 4, 50)` neighbours for a validated `limit` in `1..20` (default 8). The port returns at most `limit` hits plus the number of candidates examined and whether the budget was reached.

Result semantics:

- A hit is one `RetrievedChunk`: chunk id, note id, the note's current title, `ordinal`, `text`, and `startOffset..endOffset`, plus the raw cosine distance from the index. Lower distance means closer; it is not a similarity and is not normalized or thresholded here.
- Hits are ordered by `(distance, chunkId)`, so equal distances break deterministically by chunk id. Duplicate chunk ids collapse to one hit.
- Only live sources count. A candidate is dropped when its chunk row is missing, its note row is missing, the note is soft-deleted, or the note is not `INDEXED`. A note that is being re-chunked or re-embedded (`STALE`/`INDEXING`/`CHUNKED`/`FAILED`) is hidden until the pipeline restores `INDEXED`: correctness wins over temporary availability.
- Post-filtering can yield fewer than `limit` hits when the budget is consumed. `candidateLimitReached` reports that case; retrieval does not retry with a larger budget, cache results, or scan the table.
- An empty index, or no rows for the current model family, is a normal empty result: zero hits, zero examined candidates, and exactly one query embedding. Retrieval never reads `IndexManifest`; readiness gating stays where it is.
- The embedder is the only capability boundary. An unavailable embedder or an invalid (wrong-length or non-finite) vector fails the search before any note, chunk or embedding is read for mapping.

## Lexical Retrieval Stage (2026-11-16)

Valid active CHUNKED and INDEXED source chunks are eligible without embeddings. Each query reads one coherent committed corpus snapshot, validates version/hash/original UTF-16 text offsets, and computes transient bilingual BM25-lite statistics over that entire corpus and current note titles. A source changed after the snapshot can be visible in that call; the next call reads fresh committed data. No cache, persistent token table, job, note state transition, or generated result is introduced.

Hits contain chunk/note identity, current title, ordinal, original text/offsets and a raw positive score. Exact normalized token matches include accents and numeric date components; distinct chunks from the same note remain available. Default limit is 8, range 1..20; ties use ascending chunk id. Normalization, fusion, thresholds and note-level deduplication belong to the hybrid ranking stage below.

`lexicalScorerVersion=1` records a successful complete pass over a nonempty eligible corpus, even with no hits. It does not certify full-library coverage or stored metadata. Empty/stopword-only queries and empty corpora do not publish it. Chunking and embedding writers preserve it through an atomic partial manifest transform; lexical publication preserves their versions and timestamps and never downgrades a newer lexical marker. Readiness remains unchanged.

## Hybrid Ranking Stage (2026-11-16)

Ask AI's retrieval result is now one ranked, bounded context instead of two raw score lists. A question runs the semantic retriever first and the lexical retriever second, each over the same fixed pool of 20 candidates; failures and cancellation propagate unchanged, an exhausted candidate budget is not retried, and nothing is cached or persisted.

Result semantics:

- A returned `HybridChunk` carries chunk/note identity, the note's current title, ordinal, original text and UTF-16 offsets, the fused `score`, a normalized `lexicalScore` (`0.0..1.0`, `null` when the chunk came only from the semantic pool) and a `semanticSimilarity` (`0.0..1.0`, `null` when it came only from the lexical pool). The absent component contributes `0.0`: the `0.4`/`0.6` weights are never renormalized, so lexical-only evidence caps at `0.4` and semantic-only evidence at `0.6`.
- Lexical scores are relative to the candidate pool (`raw / maxRaw`), so the strongest lexical hit is always `1.0`. Semantic scores are absolute (`1 - distance`, clamped), so a semantic-only chunk needs a similarity of about `0.667` to reach the `0.4` floor, while a lexical-only chunk needs to be the pool maximum.
- A fused score of exactly `0.4` is kept; lower or non-finite scores are not context. Equal scores break by semantic similarity, then lexical score, then ascending chunk id, so the order is deterministic.
- A chunk id found by both retrievers is one entry: the best raw lexical score, the closest distance, and the lexical hit's metadata. At most 3 chunks of one note are returned; other notes' chunks move up rather than the note being collapsed to a single chunk.
- The context is 6 chunks by default and never more than 8. Each candidate costs 16 estimated tokens of overhead plus title and text at `ceil(chars / 4)`, and chunks are added in fused rank until the 1,336-token estimate of the 2,048-token window (`2,048 - 512` output reserve `- 200` prompt reserve) would be exceeded. An oversized chunk is skipped rather than truncated and the scan continues, so long chunks can return fewer than the 5-chunk working target.
- No candidates, or no candidate above the floor, returns an empty result with the raw pool sizes still reported. No placeholder chunk, fixed "no context" note or generated text is created, and no note, chunk, embedding, job or result row is written; the only write in the path remains the lexical retriever's existing manifest marker.

## Implemented Ask Session UI (2026-11-16)

The `ask-ai-chat-ui` slice stores one question/answer exchange only in its entry ViewModel. Stop
discards the entire partial answer while retaining the question; clear and explicit navigation
exits reset all session state. Activity recreation retains the exchange; process death restores
none of its content. Each submit captures the current UI language without earlier messages.
No AI Job, AI Result, AI Source or Note is written by this UI slice. Production now uses the grounded stream described below; saving remains a successor feature.

## Grounded Ask Execution

One `AskRequest` captures the question and supported UI language. The production stream retrieves,
revalidates and budgets current chunks, then freezes exactly the retained evidence. A completed
`AskSource` is an in-memory context snapshot with note id, title, retained chunk ids and excerpt;
it is not a persisted AI Source or a model-authenticated citation. Several chunks of one note share
one disclosure entry, preserving first retained rank. Sources appear only after completion.

No valid context completes with the fixed English/Spanish insufficient-information answer and no
LLM invocation. With related context that lacks the fact, the strict model prompt requires the same
refusal; relevance alone cannot establish answerability. An exact refusal has no claimed sources.
Too-long questions, retrieval failure and unavailable/generation failure remain distinct errors.

Source expansion is session state. Opening an existing source reads its current note, while a
missing/soft-deleted source shows unavailable feedback. Snapshots remain unchanged after edits.
Stop/errors clear partial output and sources; clear, navigation and replacement reset all metadata.
Configuration recreation retains the current exchange; no session or generated answer is saved.

## Engineering Pipeline and Semantic Acceptance Boundary (2026-11-17)

Owner-authorized `ask-ai-answer-pipeline` implements the existing memory-only Ask Session and
app-owned context sources. A request language snapshot says which language was requested; it does
not prove that generated output obeys it. Context references say which notes/chunks were supplied;
they do not certify factual support for every sentence. Pipeline acceptance enables separately
reviewed Save and local/no-network execution work, with no new entity/schema or persistence rule.
Original grounded-answer/output-language requirements and their blocked evidence remain mandatory
through generation qualification and final physical offline acceptance.

Within one completed exchange, only the latest source-open request may navigate. A newer source
selection invalidates earlier lookups even if cancellation is non-cooperative; clear/new execution
also invalidates them. This is a mechanical lifecycle guarantee, not semantic model qualification.

## Normal manual index run (2026-11-17)

Settings can explicitly rebuild a finite snapshot of active nonblank notes, including already
indexed notes. A run captures id/body/title/updatedAt revisions and reports actual processed,
indexed, failed and superseded outcomes after chunking and embedding, with a fixed total.
Blank and deleted notes are excluded from retrievable totals. Pending covers NOT_INDEXED/STALE;
indexing covers INDEXING/CHUNKED. An observed positive manifest marker is not library coverage.

The run belongs to the application process, so destination disposal/rotation do not cancel it.
Explicit cancellation retains completed work and makes unfinished current work retryable.
Changed/deleted revisions are skipped and new notes do not extend the snapshot. Only a wholly
successful unchanged nonempty snapshot may set lastFullIndexAt; lastIndexedNoteAt remains
actual stage activity. Null timestamps mean not yet. Run progress is not persisted/resumed
after process death; the recovery successor retains that responsibility.

Cancellation races at finalization have one winner: Cancel admitted before completion preserves
the prior lastFullIndexAt; after completion has been admitted, its commit finishes and the run
ends COMPLETED, or FAILED if the commit fails. A late Cancel cannot relabel committed work.

## Pending explicit app-language semantics (2026-11-20)

Owner-approved clarification,2026-11-20; requirements pending implementation, not acceptance:
- Keep English and Spanish UI/resources. Settings offers exactly English and Español, persisted independently of the device language; English is the first-launch default. No automatic device-language following.
- The selected app language controls UI and each new AI execution, including Retry. In-flight requests and existing drafts retain their initial language snapshot. Changing language does not translate stored notes.
- Retain every note in Ask retrieval; no language detection, language metadata, automatic exclusion or per-note warning dialog. Ask and Transform show discreet persistent localized guidance: use notes (and Ask questions) in the selected language; other languages may reduce accuracy. No dismiss checkbox is needed.
- Required quality is same-language English notes/questions/output and same-language Spanish notes/questions/output. Translation, cross-language retrieval and mixed-language selections remain usable on a best-effort basis, without a quality guarantee. This does not waive fidelity, source isolation, correct counts, supported answers or contextual refusal within the supported contract.
- Gemma4 E2B is the owner-selected production integration target, not yet an accepted/integrated model. Retain Gemma3/Qwen/Gemma4 prior failures and raw outputs as historical evidence, especially cross-language failures. No further model comparison is planned. The current compiled Gemma3 pin remains until verified Gemma4 integration passes.
- Revalidate Spanish-to-Spanish and English-to-English summaries/Ask with semantically equivalent facts, source coverage, absent-entity/count questions and long/related/unrelated inputs. Declare localized fixture text and expected facts before running; do not overwrite earlier fixtures or certify the new cases from old outputs.

## Current integrated generation configuration (2026-11-21)

Gemma4 E2B IT standard artifact is integrated in the feature branch with immutable official source, exact2,588,147,712bytes/SHA256181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c and Apache License2.0. EmbeddingGemma183,816,181bytes and its Gemma Terms acceptance remain unchanged. Runtime staysLiteRT-LM0.19.1CPU; generation uses deterministictemperature0 and source-isolatedsummary-v3 JSON/budget/word-boundary handling. Prior no-selection/size/hosting claims above describe historical stages and are superseded for current integration.

The new frozen same-language-v1 physical candidate and actualproduction-Hilt outputs pass individually reviewedEN/ES facts, contextual refusal and S1-S4source isolation. Old cross-language failures are retained as best-effort limitations; no translation or mixed-language guarantee is inferred. Final independent acceptance, downstream explicit Settings language/guidance, original language/grounding revalidation and final physical MVP gate remain separate.

Combined installed bytes2,771,963,893 (~2.77GB decimal). The6GBfree advisory covers normal partial-to-final rename plus worst-case simultaneous LLMpartial/tmp copy, embedding and64MiBmargin (~5.43GB). Runtime storage preflight remains remainingbytes+64MiB, not a new mandatory6GBthreshold. Existing old-model metadata safely fails pin matching; startup verification/setup can adopt a matching newfinal file by size/hash or expose re-download, without deleting personal notes or the historical model file.