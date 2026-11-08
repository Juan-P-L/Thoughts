# Validation: tag-management-and-filtering

- Feature id: `tag-management-and-filtering`
- Worktree / branch: `my_thoughts-worktrees/tag-management-and-filtering` / `feature/tag-management-and-filtering`
- Base commit: `9b63929`
- Spec: `docs/specs/tag-management-and-filtering.md`
- Validated on: 2026-11-08 (independent feature-validator subagent)
- Verdict: **accept**

## Skills loaded

The validator loaded and applied, before reviewing the feature:

- `.agents/skills/testing-setup/SKILL.md`
- `.agents/skills/jetpack-compose-performance/SKILL.md`
- `.agents/skills/edge-to-edge/SKILL.md`
- `.agents/skills/navigation-3/SKILL.md`

The spec marks `android-cli` as reference-only; it was not needed beyond `adb` state inspection.

## Scope assessment

In scope and implemented: free-form tags in the existing editor (add, remove, blank/duplicate handling,
busy/error states), tag labels on note cards, a filter row limited to tags used by active notes,
multi-tag AND filtering, filtered-empty state with `Clear filters`, clear-on-create, and session-scoped
filter state that survives tab switches, editor push/pop and activity recreation.

Out of scope and correctly absent: global tag manager, tag rename/delete UI, tag colors/hierarchy,
autocomplete, search, AI/transform, export/import, folders, rich text, saved filters, OR filters,
process-death filter persistence, and any new route. No ObjectBox entity, index, schema, dependency,
permission, backup rule, network call or `init.sh` change was introduced.

## Verification actually run

All Gradle invocations were run from Git Bash (`C:\Program Files\Git\bin\bash.exe`) through
`bash scripts/gw.sh` with output redirected to log files.

| Command | Result | Counts |
| --- | --- | --- |
| `./init.sh` | exit 0 | printed "Baseline verification passed." |
| `:app:testDebugUnitTest --rerun` | BUILD SUCCESSFUL | 14 suites / 85 tests / 0 failures / 0 errors |
| `:app:connectedDebugAndroidTest` (`emulator-5554`, API 37) | reviewed fresh XML from the implementer rerun; not rerun again | 15 tests / 0 failures — `AppNavigationTest` 7, `NoteEditorCrudTest` 3, `TagManagementTest` 5 |
| `:app:testDebugScreenshotTestDefaultTestSuite` | reviewed fresh XML; not rerun again | 16 previews / 0 failures — Notes 11, shell 5 |
| `:app:lintDebug` | reviewed fresh report; not rerun again | 0 errors / 11 known warnings |

Unit suites of interest: `NoteListBuilderTest` 10, `NotesViewModelTest` 15, `NoteEditorViewModelTest`
15, `TagRepositoryTest` 7, `NoteTagRepositoryTest` 5. Connected `TagManagementTest` cases:
`addsAndRemovesATag`, `addingSameTagInDifferentCaseKeepsOneChip`, `filtersByOneAndTwoTags`,
`filteredEmptyStateClears`, `filterStateSurvivesNavigationAndRecreation`. Screenshot references include
the new `NotesFilteredTwoTagsPreview`, `NotesFilteredEmptyPreview` and `EditorWithTagsPreview`.

The evidence reports postdate the last source edit, so the validator read them instead of rerunning the
device suites, and re-ran `init.sh` plus the unit suite independently.

## Spec conformance

All 12 acceptance scenarios are implemented and covered; all 13 Validator Checklist items pass.
Confirmed in particular:

- case-insensitive tag identity through `TagRepository.getOrCreate`, first spelling kept, idempotent
  attach, remove keeps the `Tag` row;
- one-tag membership and two-tag AND intersection proven in JVM (`NoteListBuilderTest`,
  `NotesViewModelTest`) and through the UI (`TagManagementTest`);
- unused tags and orphan links never produce a card chip, filter option or visible note; stale
  selection ids are pruned permanently;
- tag edits never touch `Note.updatedAt`, `indexState` or list order;
- filter state survives tab switches, editor push/pop and activity recreation and resets on process
  death (documented);
- EN/ES copy complete, Spanish is a real translation, no icon/Markdown library added;
- `clearLibrary()` removes notes and tags; `AppNavigationTest` and `NoteEditorCrudTest` stay green.

## Findings by severity

No blocking, high or medium findings.

### Low

1. Editor removable tag chips used Material `InputChip` defaults instead of the DESIGN.md
   `surfaceContainerHigh`/`onSurfaceVariant` chip fill. **Addressed after acceptance**: explicit
   `inputChipColors` plus a regenerated `EditorWithTagsPreview` reference; the unit and screenshot
   suites were re-run green afterwards.
2. Card tag chips truncate short names at 320 dp / 1.3x because every chip is weighted equally. Full
   text remains in semantics and nothing clips; accepted as polish.
3. No direct unit assertion that `Note.updatedAt`/`indexState` are unchanged after a tag edit.
   **Addressed after acceptance**: `submitTagTrimsAndResolvesCaseInsensitively` now asserts both;
   re-run green.
4. Tag names have no maximum length. Local single-user app, rendered as plain `Text`; accepted.
5. No dedicated dark-theme selected-filter screenshot. Light reference plus instrumented
   `assertIsSelected` cover the semantics; accepted.

## Security assessment

Feature-scoped review per `references/security-checklist.md`: no blocking or notable findings. No
secrets, no auth surface (single local user), tag names are trimmed and non-blank checked, no
SQL/HTML/URL/path sinks, data stays in the app-private ObjectBox database, Auto Backup stays disabled,
no network or `INTERNET` change, and no new dependency or build-script change.

## Documentation / harness assessment

`ARCHITECTURE.md`, `docs/domain-model.md`, `docs/technical-discovery.md` and
`docs/risks-and-open-questions.md` describe the shipped behavior and residual risks consistently with
the code. `PROGRESS.md` and `feature_list.json` were accurate at validation time, and `init.sh` remains
a non-blocking `gradlew --version` + `assembleDebug` gate. The spec and the new sources, tests,
`clearLibrary()` helper and screenshot references were untracked and are included in the single
feature commit.
