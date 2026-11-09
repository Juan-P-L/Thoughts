# Domain Model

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
The product-level state derived from model packs and the index: `NOTES_ONLY`, `READY`, or `DEGRADED`.

### AI Job
One user-triggered AI operation. Fields: `id`, `action` (`SUMMARIZE`, `PRESET`, `GENERATE`, `ASK`), `scope` (`SELECTION` or `LIBRARY`), `sourceNoteIds`, `presetId`, `userPrompt`, `llmModelVersion`, `embeddingModelVersion`, `promptTemplateVersion`, `createdAt`, `state`, `error`. The Transform picker does not create a job; it hands the ephemeral selected ids and preset id to the later AI feature, which snapshots them into this model.

### AI Result
The output of an AI Job. Fields: `id`, `jobId`, `contentMarkdown`, `createdAt`, `savedNoteId`, `completedAt`. An AI Result is not a Note until the user saves it.

### AI Source
A reference from an AI Result to the Note and optional Chunk that supported it. Fields: `resultId`, `noteId`, `chunkId`, `rank`, `excerpt`, `noteTitleSnapshot`.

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
- `CHUNKED`: chunks, character offsets, content hashes, and the chunking version are current. Embeddings and lexical metadata are **not** built, so the note is not ready for Ask AI.
- `INDEXED`: chunks, embeddings, and lexical metadata are current. Only the embedding pipeline may write it.
- `FAILED`: the last indexing attempt failed; retry is available later.

Rules:
- Creating or editing a note marks it `STALE` (or `NOT_INDEXED` when the body is blank) and schedules a reindex pass for that note.
- The chunk stage moves `STALE -> INDEXING -> CHUNKED`, or clears chunks and ends at `NOT_INDEXED` for a blank body. It never writes `INDEXED`; that transition belongs to the later embedding stage.
- Chunking is deterministic. Paragraphs end at a blank or whitespace-only line. Paragraphs over 250 words split after `.`/`!`/`?` followed by whitespace or at a line break; an oversized sentence splits at the word boundary before the 250-word cap. Chunks target 150-250 words, pack whole paragraph/sentence units, and overlap the previous chunk by about 15%. Chunk text is exactly `bodyMarkdown.substring(startOffset, endOffset)` (UTF-16 indices); `contentHash` is lowercase hex SHA-256 of the UTF-8 chunk text; ordinals start at 0; `indexVersion` and `chunkingVersion` are 1.
- Reindexing a note replaces its chunks and embeddings atomically; it never mixes versions. The old set is deleted before the replacement is written in one transaction.
- Index-state writes use a body-guarded compare-and-set. If the user saves a different body during a pass, the pass cannot mark the snapshot `CHUNKED`; the editor's `STALE` state wins and the editor-scheduled pass handles the new body.
- A failed pass sets `FAILED` only while the body is still current. There is no automatic retry or startup sweep in this slice; the next edit schedules a new pass.
- Importing notes marks them `NOT_INDEXED` and does not schedule indexing; they are processed on the next edit until an import/recovery sweep is added.
- The Index Manifest records `chunkingVersion = 1` and `lastIndexedNoteAt` after a successful chunk write. Preserved `embeddingModelId = ""`, `lexicalScorerVersion = 0`, and `hnswIndexVersion = 0` explicitly mean embeddings and lexical metadata are pending. Changing the embedding model or chunking version forces a full rebuild.
- The index is disposable: deleting it never deletes notes.

### Model Pack State
- `ABSENT`: not downloaded.
- `DOWNLOADING`: download in progress, resumable.
- `VERIFYING`: checksum and size validation.
- `INSTALLED`: ready to load.
- `CORRUPT`: validation failed; the pack must be downloaded again.
- `FAILED`: download or install failed; retry is available.

Rules:
- AI Readiness is `READY` only when both the LLM and embedding packs are `INSTALLED` and the index is usable.
- `NOTES_ONLY` applies when no usable pack is installed. `DEGRADED` applies when at least one pack is installed but AI cannot run, for example because the embedding pack is corrupt or the index failed.
- Replacing the LLM pack does not require reindexing. Replacing the embedding pack does.
- The app never loads a pack whose size or SHA-256 does not match the manifest.
- Before the first download, the setup UI must show the Gemma notice (`model-packs/NOTICE.txt`) and terms (`model-packs/GEMMA_TERMS.md`) plus an explicit acceptance; `model-pack-download` ships the artifacts only, and `ai-readiness-states` owns the acceptance UI.
- The pinned manifest is compile-time; there is no remote manifest fetch, update check, or version negotiation. Production pins are verified against the immutable `model-packs-v1` release: each role's `sourceUrl`, `sha256`, and `sizeBytes` are filled with the hosted release values. A synthetic blank or partially pinned entry fails closed as `NotConfigured`, sends no request, and writes no row; production being configured does not weaken that validation. Changing a pin is a release action that needs a new release tag and a fresh size/SHA-256 check.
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
- Cancelling stops generation and discards the partial AI Result.
- If the app is killed, the job is marked `FAILED` on next launch; no AI Result is saved.

### Ask Session State
- `IDLE` -> `RETRIEVING` -> `GENERATING` -> `ANSWERED`, with `CANCELLED` and `FAILED` as terminal states.
- Starting a new question replaces the previous exchange in the session.
- Leaving the Ask AI screen discards the session.

### AI Readiness
- `NOTES_ONLY`: no usable model pack. Notes features work; AI entry points are disabled with a setup call to action.
- `READY`: both packs installed and the index is usable. All AI actions are enabled.
- `DEGRADED`: one pack is missing/corrupt or the index is stale/failed. AI actions are disabled or show a repair action; notes remain usable.

## Important Scenarios

### Capture and Index
The user creates a note. The app saves the note and its tags, marks the index `STALE` (or `NOT_INDEXED` for a blank body), and schedules a reindex pass for that note. The chunk stage writes `INDEXING`, stores deterministic chunks with offsets and hashes, becomes `CHUNKED`, and records the chunking version. Embeddings and lexical metadata are added later by the embedding stage, which alone marks the note `INDEXED`. The UI shows a subtle index state, not a blocking spinner.

### Organize and Filter by Tags
The user opens a saved note, types a tag name and submits it; the app resolves the name case-insensitively, reuses an existing tag if present, and attaches it to the note. Removing a tag detaches only that note; the tag row is kept. The Notes list shows tags on cards and offers the tags used by active notes as filters. Selecting several filters narrows the list to notes that have all of them (AND). Unused filters are cleared automatically, and the filter selection lives for the current app process only: activity recreation and in-app navigation keep it, a process restart starts unfiltered.

### Select Notes for Transform
The user opens Transform and sees every active note, independent of the Notes tab's search and tag filters. Tapping a row or its checkbox toggles that note; Select all and Deselect all act on the rendered list, and a note soft-deleted or purged by any writer disappears from the list and the selection. The user chooses exactly one preset (Summarize by default). The selected count and the `Transform (n)` action reflect the selection, and the action is disabled at zero. The selection and preset are ephemeral ViewModel state: they survive tab switches, the prompt push/pop and activity recreation, but a process restart starts empty. The prompt handoff carries only `sourceNoteIds` in rendered order and `presetId`; no AI Job, prompt template or result exists until a later feature creates one.

### Summarize a Selection
The user selects one or more notes and chooses Summarize. The app reads a snapshot, builds a grounded prompt, streams the result into a preview, and shows Save as Note / Discard. Saving creates a Generated Note with provenance. Discarding leaves the Library unchanged.

### Transform Preset
The user selects notes and a preset (key insights, action items, timeline). The app uses the same preview and save flow as Summarize. The preset only changes the prompt; it does not change the job or result model.

### Generate a New Note
The user selects notes, writes an optional instruction, and generates. The result is a draft note with a suggested title. The user edits it if needed and saves it as a Generated Note.

### Ask AI Across the Library
The user asks a question. The app retrieves chunks with hybrid search, builds a context block with note titles and IDs, and streams a grounded answer. Sources are hidden by default and expandable. If no chunk passes the relevance threshold, the app returns a fixed "insufficient information" answer without calling the model. The user may save the answer as a note.

### Model Setup
The user opens AI setup, sees the total size and license, starts the download, and can leave the screen while it runs. The download engine preflights app-private storage, writes a resumable partial file, reports progress and retries, verifies the exact size and SHA-256, and installs the verified file atomically. If the download fails or is cancelled, the user can retry or continue in Notes-Only Mode; notes are never blocked by model setup.

### Import
The user imports a versioned ZIP bundle through the Storage Access Framework. The app validates the archive and all required relationships before a single database transaction, then upserts records by their same-device IDs while preserving unrelated local records. Notes, tags, note-tag links, timestamps, AI jobs/results and AI source snapshots are restored. Chunks and embeddings are disposable and omitted; imported notes are marked `NOT_INDEXED` for the indexer to process, the old index manifest is cleared, and source chunk IDs are cleared while source excerpts/title snapshots remain readable if a source note is unavailable. Invalid archives make no database changes. The archive is a user-managed plain ZIP; encryption and cross-device ID reconciliation are not part of this feature.

## Edge Cases

- A note is empty or contains only whitespace: it is saved but not indexed for retrieval until it has content; the title falls back to "Untitled".
- A note is longer than the model context: Summarize and presets use a map-reduce flow (chunk summaries, then a final synthesis). Ask AI retrieves only the most relevant chunks.
- A tag name differs only by case: it resolves to the existing tag.
- A tag is renamed or deleted: note associations follow the rename; deletion removes the association, not the notes.
- A note selected on Transform is soft-deleted or purged elsewhere: the observation flow removes it from the list and the selection, and the count and action update.
- A tag filter selection stops matching active notes (last link removed or note deleted): the tag is dropped from the filter row and from the selection; if no filter remains, all active notes are shown.
- A note has more tags than the card shows: the card shows up to three and a `+N` label; the editor shows the full set.
- A note is edited while an AI Job runs: the job keeps its snapshot; the result is still valid for that snapshot and is marked with the snapshot time.
- A source note is deleted after a Generated Note is saved: the generated note remains; the source entry shows "source deleted".
- Storage is nearly full during download or indexing: the app blocks the operation, explains the required space, and offers cleanup or retry. The download preflight uses   the remaining bytes plus a 64 MiB margin, leaves the persisted row unchanged, and writes no body
  bytes when blocked; pre-preflight housekeeping can still delete a stale partial or unverified final.
- The process is killed during download: the partial file remains and the next download session resumes from its length with `Range`. Background progress while the app is gone is not part of this slice.
- The process is killed during indexing: the note stays `STALE`, `INDEXING`, or `FAILED` until the next edit schedules a pass. This slice has no startup recovery sweep.
- The server ignores `Range` or the hosted bytes change: a `200` response rewrites the partial from zero, and a changed server object is caught by the final SHA-256 and deleted as `CORRUPT` (no ETag/If-Range). This is safe but can force a full re-download.
- A synthetic pinned manifest entry is blank or partially filled: `download` reports `NotConfigured`, sends no request, and never invents a URL or digest. Production entries are fully pinned.
- A final model file exists without a matching `INSTALLED` row: it is hashed and adopted on a match; a mismatch is deleted before a fresh download.
- The model pack is corrupt: it is marked `CORRUPT`, AI Readiness becomes `NOTES_ONLY` or `DEGRADED` depending on whether the other pack is usable, and the user is offered a re-download.
- The embedding model changes: the entire index is rebuilt; notes remain available during the rebuild.
- The user switches the UI language: note content is unchanged; new AI responses follow the new UI language.
- The device has no network on first launch: Notes-Only Mode works; model setup explains that a one-time connection is required.
- The device is in airplane mode after setup: all notes and AI actions work; the app never attempts a network call.
