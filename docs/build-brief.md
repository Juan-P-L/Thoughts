# Build Brief

## Problem

People who keep personal notes want to reuse them: summarize them, ask questions across them, and turn several notes into a new draft. Today that usually means copying note text into a cloud AI chat, which breaks the flow, exposes private content, and depends on connectivity. On mid-range Android devices, users also lack a credible offline option that keeps notes and AI in the same place.

Thoughts is a native Android notes app that runs the language model and the retrieval index entirely on the device. Notes remain useful without AI, and AI actions work after a one-time model download, including in airplane mode.

## Current Workaround / Existing System

There is no legacy system to migrate. The reference experience is a standard notes app for capture, combined with a cloud AI chat for summarization and questions. Thoughts collapses both into one local-first app. The replacement target is the copy-paste loop and the network dependency, not an existing product.

## Target Users

- Primary: a single person keeping private notes on their own Android phone. No accounts, collaboration, or sharing.
- Secondary: a student or professional using notes for study, meeting follow-ups, and drafting from existing material.
- Context: course prototype and personal use first; public distribution is not part of the MVP.
- Reference device: Xiaomi Redmi Note 8 Pro, 6 GB RAM. Development and automated tests run on the emulator; performance and acceptance checks run manually on the reference device.

## Goals

- Capture, edit, tag, search, export, and import Markdown notes locally.
- Summarize one or more selected notes and run fixed transform presets over a selection.
- Generate a new note from one or more selected notes.
- Answer grounded questions across the whole library using hybrid retrieval, with sources available on demand.
- Run all inference offline after a one-time model pack download.
- Support Spanish and English UI and AI responses.
- Remain usable on a 6 GB mid-range device with Android 10 or newer.
- Keep the user in control: every AI output is a draft until accepted.

## Non-Goals

- Accounts, login, multi-user access, collaboration, sharing, sync, or any backend.
- Any network call during note capture, retrieval, inference, or reading. The network is used only for the one-time model pack download.
- Cloud AI providers, remote APIs, or system models that require connectivity.
- Voice input, audio, images, OCR, vision, or file attachments.
- Rich-text WYSIWYG, block editors, folders, plugins, or note version history.
- Web, desktop, iOS, or tablet-first layouts.
- Background or proactive AI suggestions.
- Persisted Ask AI chat history. Ask sessions are ephemeral; an answer can be saved as a note.
- Analytics, telemetry, or cloud crash reporting.
- Custom model import UI, model training, or fine-tuning. Developer sideloading is acceptable for testing.
- Trash or archival workflow. Deletion uses an undo window in the MVP.

## MVP Slice

The MVP is one end-to-end loop that proves the product on the reference device:

1. First launch works in Notes-Only Mode. The user can create notes immediately and may skip AI setup.
2. The user downloads the language model pack and the embedding model pack once (target total: about 0.7-0.9 GB installed, with about 1.5 GB free recommended during download and verification), with progress, storage checks, checksum verification, and retry. After that, AI actions work in airplane mode.
3. The user writes a Markdown note, adds tags, and finds it through search and tag filters. Saving triggers background chunking, embedding, and indexing.
4. The user selects one or more notes, chooses Summarize or a transform preset (key insights, action items, timeline), and sees a streamed result. The result is a draft that can be saved as a Generated Note or discarded.
5. The user asks a question across the whole library. The app retrieves chunks with hybrid search, streams a grounded answer, and exposes sources on demand. The answer can be saved as a note.
6. Generated notes keep an AI badge and provenance links to their source notes.
7. Settings shows AI Readiness, model pack state, index state, reindex, export/import, and local diagnostics.
8. The complete loop is verified with the device in airplane mode.

## Validation Plan

- Emulator and CI: unit tests for chunking, hybrid scoring, prompt construction, state machines, and export/import; ObjectBox and HNSW tests; Compose UI tests; screenshot tests for core states; deterministic fakes for the LLM and embedder; a no-network assertion for AI actions.
- Reference device, per milestone: manual install, model download over Wi-Fi, then an airplane-mode acceptance script covering the MVP loop. Measure cold start, model load, first token, full answer time, peak RAM, thermal behavior, and battery impact.
- Retrieval quality: a small bilingual evaluation set (20-30 questions with expected source notes). Measure recall@k and groundedness, and compare lexical-only, semantic-only, and hybrid retrieval.
- Resilience: app kill during download and indexing, storage nearly full, corrupt model file, missing model pack, and index rebuild.
- Test depth is proportional: automated tests run in CI/emulator; the physical device is used for acceptance and benchmarks per milestone, not for every task.

## Success Criteria

Provisional targets to confirm on the reference device:

- Notes CRUD, tags, search, export, and import work with no model pack installed.
- All AI actions complete with the device in airplane mode and make zero network requests.
- With the model pack installed, a 500-word summary reaches its first token in 8 seconds or less and completes in 45 seconds or less; Ask AI reaches its first token in 10 seconds or less and completes in 60 seconds or less.
- Peak app memory during inference stays below 2.5 GB; no OOM or ANR on the 6 GB device; the app remains responsive while generating.
- Indexing 1,000 notes (about 300 words each) completes in under 10 minutes in the background; a single edited note reindexes in under 2 seconds; retrieval over 10,000 chunks takes under 300 ms.
- When sources are expanded, the cited notes support the answer in at least 80% of the evaluation questions.
- When retrieval finds no usable context, the app says the notes do not contain enough information instead of inventing an answer.
- Export/import round-trips notes, tags, timestamps, and generated-note provenance without loss.
- Spanish and English UI and AI responses are acceptable to the user in a manual review.

## Notes

- Documents and code are in English; product UI supports Spanish and English.
- Chosen on-device stack: LiteRT-LM for the language model, MediaPipe Text Embedder with EmbeddingGemma 300M for embeddings, and ObjectBox with HNSW for storage and vector search.
- ObjectBox's published license is a beta license; review the exact version's terms before any public distribution or open-sourcing.
- The visual direction is inspired by the Stitch "Fluid Emerald M3 Notes" concepts. The fictional cloud, Gemini, and sync claims in those mockups are not product requirements.
- The product is local-first by design. Any future sync or cloud feature would be a separate product decision and a new architecture.