# Validation: export-import-backup

- Feature id: `export-import-backup`
- Worktree / branch: `my_thoughts-worktrees/export-import-backup` / `feature/export-import-backup`
- Base commit: `b5ce180`
- Spec: `docs/specs/export-import-backup.md`
- Validated on: 2026-11-09 (independent feature-validator subagent, two passes)
- Verdict: **accept** (second pass; first pass returned `revise`)
- Post-acceptance fix: 2026-11-09 import-on-fresh-install defect; independent revalidation returned `accept`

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
- Errors are generic and localized; unexpected exceptions are logged locally with `Log.w("Backup", ...)`
  for diagnosis and are not expected to contain note content, excerpts, or archive payloads.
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

## Post-acceptance fix: import on a fresh install (2026-11-09)

After PR #9 merged into `main`, the user reported that importing a backup did not work. The
orchestrator reproduced it on `emulator-5554` with a cleared app install and a valid 347-byte
archive (two notes, one tag, one link) opened through the SAF picker: the UI showed the generic
failure message, and logcat showed:

```
E/BackupRepro: java.lang.IllegalArgumentException: ID is higher or equal to internal ID sequence: 1 (vs. 1). Use ID 0 (zero) to insert new objects.
  at io.objectbox.Cursor.collect313311(Native Method)
  at com.thoughts.app.data.objectbox.entity.TagEntityCursor.put(TagEntityCursor.java:52)
  at io.objectbox.Box.put(Box.java:373)
  at com.thoughts.app.data.backup.ObjectBoxBackupRepository.restore(ObjectBoxBackupRepository.kt:176)
```

Concretely: `ObjectBoxBackupRepository.restore` upserts rows with their archived IDs. ObjectBox
only accepts an explicit ID below the store's current maximum; a fresh install starts with an
empty store, so the first archived ID is rejected before any record is written. The existing tests
always seeded data first, so they never exercised a fresh-install restore.

Fix: before the upsert, seed disposable rows until ObjectBox's internal sequence has passed every
incoming ID, then delete them. Explicit-ID writes then succeed while preserving same-device ID
semantics. The generic Settings error path now logs the unexpected exception with
`Log.w("Backup", ...)` for diagnosability. New regression tests
`importIntoEmptyStoreRestoresNotesTagsAndLinks` and
`importIntoEmptyStoreRestoresAiProvenanceWithOriginalIds` fail with `IllegalArgumentException`
without the fix and pass with it.

Recorded evidence for the fix (independent revalidation returned `accept`):

- `bash scripts/gw.sh :app:testDebugUnitTest --rerun` — 16 suites / 100 tests / 0 failures /
  0 errors / 0 skipped.
- `bash scripts/gw.sh :app:connectedDebugAndroidTest` — 16 tests / 0 failures / 0 errors on
  `Thoughts_Test(AVD) - 17`.
- `:app:assembleDebug` BUILD SUCCESSFUL; fresh-install device import via the SAF picker showed
  `Restored 2 notes and 1 tag.` and both notes plus the `Work` tag in the Notes list.
- `app/objectbox-models/default.json` content is unchanged; no permission, dependency,
  archive-format or backup-policy change.

### Independent revalidation of the fix

The independent feature-validator returned **accept** for the defect fix. It loaded the spec,
harness, validation references and the diff; reran `./scripts/gw.sh :app:testDebugUnitTest` in the
worktree (focused backup suite 13/13, full suite 100 tests / 0 failures), reproduced the original
failure without the fix with the exact `IllegalArgumentException` on `restore`, and inspected the
fresh connected XML (16 tests / 0 failures / 0 errors) and the recorded SAF smoke evidence. It found
no Critical or High issues and one non-blocking Medium hardening item: the reservation loop was
unbounded by archived IDs.

Applied after acceptance: archived IDs are capped at `1_000_000` in `validate()`, so a tampered
archive fails before any mutation instead of reserving an extreme sequence; a regression test
(`outOfRangeArchivedIdIsRejectedWithoutChangingTheLibrary`) covers it and `ARCHITECTURE.md` and
`docs/risks-and-open-questions.md` document the cap. The two Low documentation items (stale
"internal details are not logged" sentence and the uncommitted handoff state) were also resolved.
Post-hardening re-run in the same worktree: focused backup suite 14 tests / 0 failures,
`:app:testDebugUnitTest --rerun` 16 suites / 101 tests / 0 failures / 0 errors,
`:app:connectedDebugAndroidTest` 16 tests / 0 failures / 0 errors, and `./init.sh` printed
`Baseline verification passed.`
