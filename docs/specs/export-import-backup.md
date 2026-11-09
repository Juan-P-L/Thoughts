# Feature Implementation Spec: Export and import a backup

## Source Feature

- `id`: `export-import-backup`
- `area`: `data`
- `depends_on`: `note-editor-crud`, `tag-management-and-filtering`
- `status`: `not_started`
- `source`: `feature_list.json`

## Relevant Skills

- `.agents/skills/feature-spec/SKILL.md`
- `.agents/skills/feature-implementer/SKILL.md`

## Goal

Let the user save a portable ZIP backup to a location chosen through Android's Storage Access Framework (SAF), then restore that backup on the same device. The archive preserves notes, tags, note-tag links, timestamps, and generated-note provenance. It contains no account or device identifier and requires no storage permission.

Import is a validated, transactional upsert by the stable ObjectBox IDs from a same-device backup. Existing matching records are restored from the archive; unrelated local records remain. Malformed or unsupported archives make no database changes. Rebuildable chunks, embeddings, and index manifests are omitted; imported notes are marked `NOT_INDEXED` so the indexing pipeline can process them.

## Non-Goals

- Cloud storage, synchronization, sharing, encryption/password management, or cross-device ID reconciliation.
- Export to PDF, Markdown files, or other formats.
- Backing up model packs, embeddings, chunks, diagnostic logs, or ephemeral Ask Sessions.
- Building the note indexing pipeline; import must mark affected notes for indexing using the existing `IndexState` model.

## Job Story

When I need to keep or restore my local notes, I want to export and import a backup through Android's file picker, so I can move the archive somewhere I control and restore it later on this device.

## Users And Permissions

- The single local user can choose a destination/source URI through `CreateDocument` and `OpenDocument`.
- Use the URI grant for the operation only. Do not request broad storage permissions.

## Acceptance Scenarios

### Export and restore

Given notes with tags, original timestamps, and a Generated Note with provenance,
When I export a backup and import it on the same device,
Then all those records and relationships are restored, while imported notes have `NOT_INDEXED` state.

### Merge behavior

Given local records not present in the archive,
When I import a valid archive,
Then those unrelated records remain unchanged and records with matching IDs are restored from the archive.

### Invalid archive

Given a malformed ZIP, missing payload, unsupported version, duplicate IDs, or invalid references,
When I import it,
Then import fails with an actionable error and the database remains unchanged.

### SAF cancellation and permissions

Given I cancel either file picker,
When the picker returns no URI,
Then no operation runs and the app remains usable. The feature works without storage permissions.

## Repository Research

### Files Inspected

- `app/src/main/kotlin/com/thoughts/app/domain/model/{Note,Tag,NoteTag,AiJob,AiResult,AiSource}.kt` — backup content and provenance.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/**` and `data/repository/**` — ObjectBox schema and transaction conventions.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/SettingsScreen.kt` — current Data section is a placeholder.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt` and `data/di/RepositoryModule.kt` — settings route and Hilt bindings.
- `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt` — isolated ObjectBox test-store pattern.
- `docs/build-brief.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `ARCHITECTURE.md` — product and persistence constraints.

### Existing Patterns To Follow

- All persistent data uses ObjectBox repositories, IO dispatching, and `BoxStore.callInTx` for rollback-safe writes.
- UI strings are localized in English and Spanish; Compose tests use semantic tags.
- ObjectBox assigns Long IDs; backup import is same-device and restores stable IDs.
- `IndexState.NOT_INDEXED` exists; no indexing worker or scheduler exists yet.

### Current Gaps

- The Settings Data section has no controls.
- There is no archive format, SAF flow, backup service, or index queue.
- AI repositories have point reads but no full-list backup surface; the backup adapter can query ObjectBox boxes directly.

## Technical Approach

- Define a versioned JSON payload inside one fixed ZIP entry (`backup.json`). Use Kotlin serialization, strict schema validation, and a bounded payload read; reject unknown archive structure/version before writing.
- Create an ObjectBox-backed backup repository that snapshots notes, tags, links, AI jobs/results/sources. Exclude chunks, embeddings, and index manifests. Validate unique positive IDs, enum values, tag normalization uniqueness, and required foreign keys before a single transaction.
- Import by ObjectBox ID with upsert semantics; retain unrelated rows. Clear chunks/embeddings for restored note IDs and set their `indexState` to `NOT_INDEXED`. Preserve source excerpts/title snapshots and clear `chunkId` because chunks are rebuilt.
- Expose export/import through a ViewModel or route using `CreateDocument` / `OpenDocument`, content resolver streams, coroutine IO, progress/result feedback, and localized errors.
- Refresh note/tag/link observers after the transaction so Settings-to-Notes navigation reflects restored rows.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/data/backup/**` — versioned archive DTO/codec and ObjectBox backup adapter.
- `app/src/main/kotlin/com/thoughts/app/feature/backup/**` — operation state/orchestration.
- `app/src/main/kotlin/com/thoughts/app/ui/settings/**`, `Navigation.kt` — SAF launchers and Data actions.
- `app/src/main/res/values*/strings.xml` — localized actions, progress, success, and errors.
- `app/src/test/kotlin/com/thoughts/app/data/backup/**` — archive, validation, transactional round-trip tests.
- `app/src/androidTest/kotlin/com/thoughts/app/settings/**` — focused UI coverage if the current harness supports SAF interaction.
- `ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md` — describe the durable archive contract and deferred indexing worker.
- `feature_list.json`, `PROGRESS.md` — implementation evidence and handoff.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` Settings / Data section.
- Screens or states affected: Settings Data actions, running, success, and recoverable error.
- New design artifact required: no; use existing ListItem and Material 3 conventions.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — add backup adapter and SAF boundary.
- `CONSTRAINTS.md`: not needed unless implementation discovers a durable new rule.
- `AGENTS.md`: not needed — no workflow change.
- Other docs: update domain/technical discovery and risks only if archive or reindex semantics need durable clarification.

## Implementation Plan

1. Implement a versioned archive codec and ObjectBox snapshot/transaction adapter with strict validation.
2. Add SAF-backed export/import operations to Settings, including clear localized outcomes.
3. Add codec/repository/UI coverage and update durable docs and harness evidence.

## Implementation Tasks

- [x] Define archive schema, strict validation, ZIP read/write, and size limits.
- [x] Export/import note, tag, link, and AI provenance rows atomically; exclude rebuildable index rows.
- [x] Mark imported notes `NOT_INDEXED`, remove stale index data for replaced IDs, and refresh observers.
- [x] Add SAF Settings actions with cancellation, running, success, and error states in English and Spanish.
- [x] Add tests for round-trip fidelity, malformed/version/reference rejection with rollback, merge behavior, and UI actions.
- [x] Update architecture/domain/risk docs and record exact verification evidence.

## Implementation Notes

- Import validates all archive IDs, enum values, required tag links and AI job/result relations before entering ObjectBox `callInTx`. Database uniqueness conflicts also roll back the transaction.
- Same-device IDs are preserved. Import updates rows represented by the archive and their note links; it leaves other notes and their tag links intact.
- The archive intentionally omits chunks, embeddings, the index manifest, and model packs. The current project has no index worker, so restored notes are durably marked `NOT_INDEXED` for the next indexing feature.
- `AiSource.chunkId` is cleared because chunks are rebuilt; its note ID, excerpt, rank, and title snapshot remain.
- A connected UI attempt to launch/cancel `OpenDocument` was made; the system picker left no resumed test Activity. The test was removed, the null-result callback remains a no-op, and its behavior is covered by `BackupPickerResultTest`.

## Verification Plan

- `./init.sh` from Git Bash for standard baseline.
- `bash scripts/gw.sh :app:testDebugUnitTest --tests '*Backup*'` for codec and ObjectBox round-trip/rollback cases.
- `bash scripts/gw.sh :app:testDebugUnitTest` for the complete unit suite.
- `bash scripts/gw.sh :app:connectedDebugAndroidTest` for Settings action visibility and navigation. The test harness cannot automate the out-of-process SAF picker: Espresso reports `NoActivityResumedException` after the picker takes focus, so cancellation is covered at the picker-result callback boundary by unit tests.
- Inspect the merged manifest and confirm no storage permission was added.

## Evidence To Capture

- Unit test counts and named backup cases, including archive round-trip, malformed input rollback, and imported index state.
- UI test result or a specific explanation of unavailable SAF automation.
- `init.sh` result and manifest permission inspection.

## Validator Checklist

- [ ] ZIP payload is versioned and malformed archives fail before mutation.
- [ ] Notes, tags, timestamps, note-tag links, and AI provenance survive a round-trip.
- [ ] Import preserves unrelated local records and is atomic for invalid input.
- [ ] Imported notes are queued for indexing and stale embeddings are removed.
- [ ] SAF uses no broad storage permission; cancellation and errors are recoverable.
- [ ] English/Spanish strings and Settings Data actions follow `DESIGN.md`.
- [ ] Tests, durable docs, `feature_list.json`, and `PROGRESS.md` contain verified evidence.
