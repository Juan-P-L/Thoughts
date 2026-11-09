# Validation: export-import-backup

- Feature id: `export-import-backup`
- Worktree / branch: `my_thoughts-worktrees/export-import-backup` / `feature/export-import-backup`
- Base commit: `b5ce180`
- Spec: `docs/specs/export-import-backup.md`
- Validated on: 2026-11-09 (independent feature-validator subagent, two passes)
- Verdict: **accept** (second pass; first pass returned `revise`)

## Pass history

1. **First pass: `revise` (6/7 Validator Checklist items).** The data behavior was correct, but the
   documented screenshot gate was red (`SettingsScreenPreview_settings`, 3.54% difference), the
   evidence overstated observer coverage, several invalid-archive sub-cases lacked direct tests, the
   UI imported a data-layer exception, and the stale-index test did not assert embeddings or the index
   manifest.
2. **Repair.** The implementer regenerated only the Settings reference, added observer-refresh and
   rollback tests, moved `BackupFormatException` to `domain/backup`, strengthened the round-trip
   assertions, and moved the SAF helper test to the UI settings package.
3. **Second pass: `accept` (7/7 Validator Checklist items).** All previous findings were verified as
   resolved against the actual diff, tests and fresh runs.

## Skills and references loaded

The validator loaded and applied `.agents/skills/feature-validator/SKILL.md` with
`references/validation-rubric.md` and `references/security-checklist.md`, plus `AGENTS.md`,
`feature_list.json`, `PROGRESS.md`, the spec and the current diff.

## Scope assessment

In scope and implemented: version 1 ZIP/JSON archive with a fixed `backup.json` entry and bounded
strict decode; export/import of notes, tags, note-tag links, timestamps, AI jobs/results/sources;
pre-transaction validation of IDs, enums, tag normalization, and relationships; atomic same-device ID
upsert that keeps unrelated local rows; removal of stale chunks/embeddings for restored notes and
clearing of the disposable index manifest; `NOT_INDEXED` marking of restored notes; observer
invalidation after commit; and Settings SAF `CreateDocument`/`OpenDocument` actions with EN/ES
running, success and error states.

Out of scope and correctly absent: cloud/sync/accounts, encryption or password management, cross-device
ID reconciliation, PDF/Markdown export, model-pack/embedding/chunk backup, indexing-worker
implementation, and any broad storage permission.

## Verification actually run

Orchestrator runs used Git Bash and `bash scripts/gw.sh`; the validator reran Gradle directly with
`--no-daemon --console=plain` and redirected logs because Git Bash is not invocable from its sandbox.

| Command | Result | Counts |
| --- | --- | --- |
| `./init.sh` | exit 0 | printed "Baseline verification passed." |
| `:app:testDebugUnitTest --rerun` | BUILD SUCCESSFUL | 16 suites / 98 tests / 0 failures / 0 errors / 0 skipped |
| Backup-focused unit suites | BUILD SUCCESSFUL | `ObjectBoxBackupRepositoryTest` 11, `BackupPickerResultTest` 2 |
| `:app:testDebugScreenshotTestDefaultTestSuite` | BUILD SUCCESSFUL | 16/16 (`AppShellScreenshotTestKt` 5, `NotesScreenshotTestKt` 11), all `diffPercent=0.0` |
| `:app:connectedDebugAndroidTest` (`emulator-5554`, API 37) | BUILD SUCCESSFUL | 16 tests / 0 failures / 0 errors, including `AppNavigationTest.settingsDataSectionOffersBackupActions` |
| Merged manifest permission inspection | PASS | no `READ_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` or `MANAGE_EXTERNAL_STORAGE`; `INTERNET` remains removed |
| `rg "import com\.thoughts\.app\.data" app/src/main/kotlin/com/thoughts/app/ui` | PASS | no matches |
| `git diff --check` | PASS | clean |

The connected suite was run by the orchestrator under the shared `emulator-5554` lock (released in a
`finally` step) before the repair; the repair changed no UI/navigation behavior, so the validator
inspected that fresh XML instead of repeating the device run. The validator independently reran the
unit and screenshot gates.

## Spec conformance

All acceptance scenarios are implemented and covered. All 7 Validator Checklist items pass:

1. ZIP payload is versioned and malformed archives fail before mutation — PASS.
2. Notes, tags, timestamps, note-tag links, and AI provenance survive a round-trip — PASS.
3. Import preserves unrelated local records and is atomic for invalid input — PASS.
4. Imported notes are queued for indexing and stale embeddings are removed — PASS (`NOT_INDEXED`,
   stale chunks/embeddings and index manifest cleared).
5. SAF uses no broad storage permission; cancellation and errors are recoverable — PASS.
6. English/Spanish strings and Settings Data actions follow `DESIGN.md` — PASS.
7. Tests, durable docs, `feature_list.json`, and `PROGRESS.md` contain verified evidence — PASS.

Coverage includes round-trip fidelity; observer emissions after import; empty ZIP, missing
`backup.json`, malformed ZIP, unsupported version, duplicate IDs, duplicate tag names, duplicate
note-tag pairs, invalid references, and tag-name collision rollback with unchanged local data; SAF
null-result cancellation at the callback boundary; and the Settings action-visibility UI test.

## Findings by severity

No blocking, high, medium or low findings remain open. The first-pass findings above were all resolved.

Non-blocking observations retained for later work:

1. A local normalized-tag-name collision aborts the whole import safely (no partial writes). Remapping
   by normalized identity is a possible future enhancement, not an acceptance scenario.
2. `OpenDocument` requests `application/zip` and `application/octet-stream`; a provider reporting
   `application/x-zip-compressed` might not surface a valid backup.
3. The Settings backup actions lack a dedicated 320 dp / 1.3x screenshot; the later
   `accessibility-and-design-pass` feature owns narrow-width and large-font verification.
4. The out-of-process SAF picker cannot be automated by the current Espresso harness; the spec
   documents this and the null-result callback is unit-tested.

## Security assessment

No blocking security findings.

- SAF URI grants only; no broad storage permission and no `INTERNET`.
- Archive input is untrusted: fixed entry name (no ZIP extraction or path traversal), one-entry check,
  64 MiB decompressed bound, strict JSON with unknown keys rejected, schema-version check,
  unique positive IDs, enum checks, and relationship validation before any write.
- Import runs in one `callInTx`; invalid input and uniqueness conflicts roll back.
- Errors are generic and localized; note content and internal details are not logged.
- The archive is intentionally a plaintext user-managed ZIP; encryption and sync are explicit
  non-goals documented in `docs/risks-and-open-questions.md`. No secrets, credentials, telemetry,
  network calls, or new dependencies were added.

## Documentation / harness assessment

`ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md`,
`docs/risks-and-open-questions.md`, the spec, `feature_list.json` and `PROGRESS.md` describe the
shipped archive contract, SAF boundary, observer invalidation, `NOT_INDEXED` behavior, stale-index
cleanup and residual risks consistently with the code. `AGENTS.md` and `CONSTRAINTS.md` correctly
needed no change. No `init.sh` change was needed; the repository remains restartable from
`./init.sh`.
