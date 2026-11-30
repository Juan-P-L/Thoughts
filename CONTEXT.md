# Context

## Glossary

### Note
A user-authored Markdown document stored locally. A note is the primary unit of capture, search, selection, and AI input.

### Generated Note
A note created from an AI result after the user reviews and accepts it. It is a normal Note with `origin = AI` and provenance links to the notes used as sources.

### Source Note
A note whose content was used as input for an AI job or cited in an AI answer.

### Tag
A free-form label attached to notes. Tags are the only organization mechanism in the MVP.

### AI Action
A user-triggered operation that uses the local language model. The MVP includes summarizing selected notes and asking a grounded question. Other transform presets and the dedicated Generate note action are deferred.

### Transform Preset
A fixed, named prompt that shapes an AI action over selected notes. Summarize is the only MVP preset. Key insights, action items, timeline, and generate note are deferred. A preset is not a separate AI capability; it is a constrained prompt template.

### Per-Source Summary
A summary that keeps a separate section for each source note. This is the multi-note summary format in the MVP, including when the notes are related. It does not require a shared topic or imply relationships between sources.

### Ask AI
A grounded question-answering flow over the whole note library. It retrieves relevant chunks, generates an answer from them, and exposes the source notes on demand.

### Library
The complete set of active notes on the device. Ask AI always operates on the Library in the MVP.

### Chunk
A contiguous fragment of a note produced for retrieval. Chunks are the unit that is embedded, indexed, and retrieved. A note has zero or more chunks.

### Embedding
A numeric vector representing the meaning of a chunk. It is produced by the local embedding model and stored locally.

### Retrieval
The process of selecting the most relevant chunks for a question by combining keyword search and semantic similarity. Retrieval happens before generation.

### Hybrid Retrieval
Retrieval that combines a lexical score (token-overlap or BM25-lite over note text) with a semantic score (embedding cosine similarity). The MVP uses hybrid retrieval.

### Grounded Answer
An Ask AI answer that is generated only from retrieved note content. If retrieval finds no usable context, the app must say that the notes do not contain enough information instead of inventing an answer.

### Citation / Source
A reference from an AI answer or generated note back to the source notes (and optionally chunks) that supported it. Citations are hidden by default and expandable on demand.

### AI Job
One execution of an AI Action, with a source snapshot, a state, and an optional error. Only one AI Job runs at a time.

### AI Job State
The lifecycle state of an AI Job: queued, retrieving, generating, streaming, completed, cancelled, or failed.

### AI Result
The unsaved output of an AI Job. It becomes a Generated Note only when the user accepts it.

### Ask Session
The ephemeral state of an Ask AI conversation. It is not persisted; only an answer can be saved as a Generated Note.

### Model Pack
A versioned, downloadable bundle containing one on-device model file plus metadata (size, checksum, license, version). The app needs two packs: a language model pack and an embedding model pack.

### Model Pack State
The lifecycle state of a model pack: absent, downloading, verifying, installed, corrupt, or failed.

### AI Readiness
The capability-aware application state derived from the model-pack rows and the index. Product-level states are notes-only, degraded, and ready. Readiness is per capability: `Transform` needs the installed language pack only; `Ask AI` needs the installed language pack and embedding pack plus a usable index (a non-blank embedding model id and a positive HNSW version). The product state is `Ready` only when every capability is ready, and the embedding pipeline now writes those markers after a note has usable vectors. AI controls are disabled with a setup call to action while their capability is not ready.

### Index
The local search structures derived from notes: chunks, embeddings, lexical metadata, and the HNSW vector index. The index is disposable and can be rebuilt from notes.

### Index State
The per-note or global state of the search index: not indexed, stale, indexing, chunked, indexed, or failed. `Chunked` means chunks, offsets, hashes, and the chunking version are current while embeddings are pending; `Indexed` means chunks and embeddings are current; only the embedding pipeline writes it. Model-free lexical retrieval accepts valid chunks in either state and computes transient token/statistical metadata on demand. A positive manifest lexical version records successful algorithm processing, not persistent statistics or full-library coverage.

### Reference Device
A compatible physical Android phone used for functional and quality acceptance with the pinned models. Its identity and Android version are recorded with the evidence; no specific model, including Xiaomi Redmi Note 8 Pro, is mandatory. Development and automated tests can run on an emulator.

### Engine Warm-Up
The transient, process-scoped state of the on-device engine handshake before the first AI action: `Cold`, `Warming`, `Warm`, or `Failed` (`NotInstalled` or `StalePack`). It is not persisted and disappears on process restart. The handshake validates that each required installed pack row matches its compiled pin; it does not load model bytes in the current slice, but the same visible contract is kept for the future loader.

### License Acceptance
The local record that the user accepted the Gemma Terms of Use before the first model download. It is stored in a DataStore preference, required by both the setup UI and the setup ViewModel, and cleared only by uninstall or clearing app data.

### Notes-Only Mode
The app state in which note capture, editing, tags, search, export, and import work fully, but AI actions are unavailable because a model pack is missing or invalid.

## Rejected / Ambiguous Terms

### AI Note
Use `Generated Note` instead. "AI note" is ambiguous: it could mean any note touched by AI, a note used as AI input, or a note produced by AI.

### Folder
Not used. The MVP organizes notes with `Tag`. A folder model implies a single-parent hierarchy and is out of scope.

### Summary
Use `Generated Note` for a saved summary and `AI Result` for an unsaved preview. "Summary" alone hides whether the content is persisted.

### Chat History
Use `Ask Session` for the ephemeral conversation state. Ask sessions are not persisted in the MVP; only an answer can be saved as a Generated Note.

### Cloud / Sync
Not used. The product has no backend, accounts, or synchronization. Model packs are downloaded once; inference never uses the network.

### Document
Use `Note` instead. "Document" suggests files or rich-text formats that the MVP does not support.

### Status
Avoid as a standalone term. Use the specific state: `AI Readiness`, `Index State`, `Model Pack State`, or `AI Job State`.
