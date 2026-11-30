# Build Brief

## Problem

People who keep personal notes want to summarize them and ask questions across them. Today that usually means copying note text into a cloud AI chat, which breaks the flow, exposes private content, and depends on connectivity. Thoughts keeps notes and these AI workflows together on an Android phone.

Thoughts is a native Android notes app that runs the language model and the retrieval index entirely on the device. Notes remain useful without AI, and AI actions work after a one-time model download, including in airplane mode.

## Current Workaround / Existing System

The replacement target is the copy-paste loop between a notes app and cloud AI. Thoughts is already under development: the reviewed baseline is local `main` at `90a682a`, merging `summarize-selection` through PR #22. Notes CRUD, tags, Home search, export/import, model setup, chunking, Transform selection, and summarize generation/save are accepted. Embedding generation, hybrid retrieval, and the Ask AI answer flow remain unimplemented.

This MVP revision was agreed on 2026-11-12. The working tree was clean before this review; no local documentary changes from an earlier review were present. This document records the revised product scope, not implementation acceptance. The harness, feature specs, and validation records have not been revised in this discovery session.

## Target Users

- Primary: a single person keeping private notes on their own Android phone. No accounts, collaboration, or sharing.
- Secondary: a student or professional using notes for study, meeting follow-ups, and drafting from existing material.
- Context: course prototype and personal use first; public distribution is not part of the MVP.
- Acceptance device: a compatible physical Android phone capable of running the pinned models. Record the actual device and Android version with acceptance evidence; Xiaomi Redmi Note 8 Pro is not required. Development and automated tests can use an emulator.

## Goals

- Capture, edit, tag, search, export, and import Markdown notes locally.
- Summarize one or more selected notes. A multi-note summary always keeps a separate section for each source, whether or not the notes are related.
- Answer grounded questions across the whole library using hybrid retrieval, with sources available on demand.
- Run all inference offline after a one-time model pack download.
- Support Spanish and English UI and AI responses.
- Remain usable on a compatible Android 10+ phone, including responsive UI and usable cancellation during inference.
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
- Key insights, Action items, Timeline, and the dedicated Generate note action. Remove their controls from the MVP; do not leave unavailable actions visible. Saving a summary or Ask AI answer as a Generated Note remains included.
- New conversational capabilities for Ask AI. Keep the previously defined ephemeral question/answer flow without adding conversational memory or follow-up capabilities.
- Advanced diagnostics, debug exports, stress suites, exhaustive benchmarks, and exhaustive comparisons between retrieval algorithms. Basic state, actionable failures, and existing local timing/error logs remain useful.

## MVP Slice

The MVP proves this loop on a compatible physical device:

1. First launch works in Notes-Only Mode. The user can create notes immediately and may skip AI setup.
2. The user downloads the language model pack and the embedding model pack once (verified total: about 2.77 GB decimal installed, with about 6 GB free recommended during download and verification, including temporary-copy fallback), with progress, storage checks, checksum verification, and retry. After that, AI actions work in airplane mode.
3. The user writes a Markdown note, adds tags, and finds it through search and tag filters. Saving triggers background chunking, embedding, and indexing.
4. In Transform, the user selects one or more notes and runs Summarize, the only available action. The editable result has one section per source for a multi-note selection. Unrelated notes are valid input: preserve their independent facts without inventing relationships. Long-input processing must retain this separation. The draft can be saved as a Generated Note or discarded.
5. The user asks a question across the whole library. The app retrieves chunks with hybrid search, streams a grounded answer, and exposes sources on demand. The answer can be saved as a note.
6. Generated notes keep an AI badge and provenance links to their source notes.
7. Settings exposes AI Readiness, model pack state, index state, reindex, and export/import. Keep the existing planned recovery for interrupted indexing and model/index failures; this revision does not replace it with manual-only recovery. Notes stay usable during failure or recovery.
8. Each new generation, including Retry after a stop or failure, takes the current UI language. A running generation and an existing draft keep their original language; changing the UI language does not translate stored notes.
9. The complete loop is verified with the device in airplane mode, including provenance and the existing accessibility baseline.

## Validation Plan

- Automated checks remain focused on correctness: chunking, embeddings, lexical/semantic/hybrid ranking, prompt budgets, job state, source mapping, persistence, and export/import; core Compose and screenshot checks; deterministic AI fakes; no-network verification for AI actions. Hybrid retrieval remains required even though exhaustive algorithm comparisons are deferred.
- Physical acceptance: install and set up both model packs on a compatible phone, then verify the complete loop in airplane mode. Check UI responsiveness, cancellation, failures/recovery, sources, saved-note provenance, and accessibility. Record device, Android version, app revision, and model versions. Timings are observations, not numeric acceptance gates.
- Quality: agree on a small Spanish/English fixture set with source notes and expected facts/sources. Include single-note, related multi-note, unrelated multi-note, and long-input summaries; Ask AI questions with supported answers and questions with insufficient context. Review fidelity, per-source separation, language, and grounding. Exhaustive recall/latency studies and the former mandatory 20-30-question algorithm comparison are deferred.
- Language regression: check new sessions and Retry after changing UI language in both directions. Inspect retained UI/session state, source and language snapshots, request prompts, generation invocation, and runtime lifecycle before attributing a stale-language answer to caching. Identical valid text is not evidence of failure by itself.
- Resilience coverage remains as previously planned for interrupted downloads/indexing, missing or corrupt packs, storage failures, and reindex. This review does not reduce recovery to a manual-only contract or require an exhaustive stress campaign.

## Success Criteria

Acceptance is functional and qualitative. The earlier numeric latency, memory, indexing, and retrieval targets are no longer release gates for this MVP.

- Notes CRUD, tags, search, export, and import work with no model pack installed.
- All AI actions complete with the device in airplane mode and make zero network requests.
- Summaries preserve the expected facts and separate every source in multi-note input, including unrelated notes and long selections, without inventing relationships.
- New executions use the current UI language; existing drafts and running executions keep their initial language. Repeated valid output is acceptable.
- The small agreed bilingual set has manually reviewed expected facts and source support; an aggregate score does not excuse unsupported claims in an accepted case.
- The complete loop runs without crashes, OOM, or ANR; the UI stays responsive and cancellation works. Observed timings are recorded for context.
- When retrieval finds no usable context, the app says the notes do not contain enough information instead of inventing an answer.
- Export/import round-trips notes, tags, timestamps, and generated-note provenance without loss.
- Spanish and English UI and AI responses are acceptable to the user in a manual review.
- Index state, reindex, planned recovery, provenance after source deletion, and accessibility remain part of acceptance. Deferred Transform controls are absent.

## Notes

- Documents and code are in English; product UI supports Spanish and English.
- Chosen on-device stack: LiteRT-LM for the language model, MediaPipe Text Embedder with EmbeddingGemma 300M for embeddings, and ObjectBox with HNSW for storage and vector search.
- ObjectBox's published license is a beta license; review the exact version's terms before any public distribution or open-sourcing.
- The visual direction is inspired by the Stitch "Fluid Emerald M3 Notes" concepts. The fictional cloud, Gemini, and sync claims in those mockups are not product requirements.
- The product is local-first by design. Any future sync or cloud feature would be a separate product decision and a new architecture.

## Authorized Engineering and Model-Quality Sequencing (2026-11-17)

After reproducible emulator and physical-phone factual/refusal/language failures, the owner approved
finishing application engineering before a bounded end-stage generation-model qualification.
`ask-ai-answer-pipeline` covers real local invocation, bounded context, deterministic empty-context
refusal, source snapshots/navigation and request-language/lifecycle rules. Its acceptance is not
acceptance of generated factual accuracy, semantic refusal or output language. Save and Offline can
consume this accepted engineering slice; Offline certifies local execution and no network.

`ask-ai-grounded-answer` and `summary-language-per-execution` remain blocked with their existing
criteria/evidence. `generation-model-qualification` will evaluate the current configuration as a
control and only a small justified compatible candidate set if needed, integrate one production
choice, and verify real bilingual facts/sources/refusal and summary-language/source preservation.
No production model picker or multiple-download workflow is added. Original semantic features need
independent revalidation, and final physical offline acceptance explicitly depends on grounding,
qualification and all original gates. This changes delivery order, not MVP quality requirements.

## Approved language and generation-model contract (2026-11-20)

Owner-approved clarification,2026-11-20; requirements pending implementation, not acceptance:
- Keep English and Spanish UI/resources. Settings offers exactly English and Español, persisted independently of the device language; English is the first-launch default. No automatic device-language following.
- The selected app language controls UI and each new AI execution, including Retry. In-flight requests and existing drafts retain their initial language snapshot. Changing language does not translate stored notes.
- Retain every note in Ask retrieval; no language detection, language metadata, automatic exclusion or per-note warning dialog. Ask and Transform show discreet persistent localized guidance: use notes (and Ask questions) in the selected language; other languages may reduce accuracy. No dismiss checkbox is needed.
- Required quality is same-language English notes/questions/output and same-language Spanish notes/questions/output. Translation, cross-language retrieval and mixed-language selections remain usable on a best-effort basis, without a quality guarantee. This does not waive fidelity, source isolation, correct counts, supported answers or contextual refusal within the supported contract.
- Gemma4 E2B is the owner-selected production integration target, not yet an accepted/integrated model. Retain Gemma3/Qwen/Gemma4 prior failures and raw outputs as historical evidence, especially cross-language failures. No further model comparison is planned. The current compiled Gemma3 pin remains until verified Gemma4 integration passes.
- Revalidate Spanish-to-Spanish and English-to-English summaries/Ask with semantically equivalent facts, source coverage, absent-entity/count questions and long/related/unrelated inputs. Declare localized fixture text and expected facts before running; do not overwrite earlier fixtures or certify the new cases from old outputs.
