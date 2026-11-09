# Validation: home-search

- Feature id: `home-search`
- Worktree / branch: `my_thoughts-worktrees/home-search` / `feature/home-search`
- Base commit: `b5ce180`
- Spec: `docs/specs/home-search.md`
- Validated on: 2026-11-09 (independent feature-validator subagent)
- Verdict: **accept**

## Skills loaded

The validator loaded and applied the `feature-validator` skill and its
`references/validation-rubric.md` and `references/security-checklist.md`. The spec marked
`feature-spec` and `feature-implementer` as the relevant planning/implementation skills; no
search-specific skill exists under `.agents/skills/`.

## Scope assessment

In scope and implemented: session-scoped lexical Home search over active note titles and Markdown
bodies, all-distinct-term matching, case and diacritic normalization on both query and note text,
title-term and phrase boosts with repository updated-at order for ties, AND composition with the
existing tag filters, clear-search that preserves tags, localized EN/ES search and no-results states,
semantics-labelled search field with a 48 dp clear action, live repository updates, and a purely
local in-memory query.

Out of scope and correctly absent: semantic/hybrid retrieval, chunk search, BM25/Ask AI behavior,
search over tags, AI provenance, deleted notes or settings, query persistence across process death,
a separate search route, query history/suggestions/highlighting/pagination, AI/network calls, new
dependencies, permissions, backup rules, or manifest changes.

## Verification actually run

All Gradle invocations were run from Git Bash (`C:\Program Files\Git\bin\bash.exe`) through
`bash scripts/gw.sh` with output redirected to log files. The device suite was serialized with the
parallel `export-import-backup` session through the shared `thoughts-device.lock` and
`ANDROID_SERIAL=emulator-5554`.

| Command | Result | Counts |
| --- | --- | --- |
| `./init.sh` | exit 0 | printed "Baseline verification passed." with `BUILD SUCCESSFUL` |
| `:app:testDebugUnitTest --rerun` | BUILD SUCCESSFUL | 15 suites / 95 tests / 0 failures / 0 errors |
| `:app:connectedDebugAndroidTest` (`emulator-5554`, API 37) | BUILD SUCCESSFUL | 17 tests / 0 failures / 0 errors — `AppNavigationTest` 7, `HomeSearchTest` 2, `NoteEditorCrudTest` 3, `TagManagementTest` 5 |
| `:app:updateDebugScreenshotTestDefaultTestSuite` + `:app:testDebugScreenshotTestDefaultTestSuite` | BUILD SUCCESSFUL | 19 previews / 0 failures; empty diffs directory |
| `git diff --check` | exit 0 | clean |

Unit suites of interest: `NoteSearchTest` 5, `NoteListBuilderTest` 13, `NotesViewModelTest` 17.
Screenshot references include `NotesSearchResultsPreview`, `NotesSearchResultsDarkPreview` and
`NotesSearchEmptyPreview`. The search-field pixel audit counted 0 px of `#E6E0E9` and 0 px of
`#36343B`, with DESIGN `#EAEDFF` present in the light search previews (462,891 / 133,149 px) and
`#1E293B` in the dark search preview (462,718 px).

The validator re-ran `./init.sh`, `:app:testDebugUnitTest --rerun` and
`:app:testDebugScreenshotTestDefaultTestSuite` independently, inspected the fresh connected-test XML
instead of re-running the shared device, and repeated the pixel audit.

## Spec conformance

Historical record for the original exact-token contract; the match contract is superseded by the
post-acceptance and revalidation sections below.

The validator confirmed:

- matching inspects only active note `title` and `bodyMarkdown`; tag text, deleted notes and AI/AI
  provenance are outside search;
- every distinct normalized query term must occur in title or body, a partial-term note is excluded,
  a title+body split match is included, and a tag-only match is excluded;
- title term hits outrank body-only hits, phrase hits receive the documented boosts, and equal scores
  keep repository updated-at order;
- query results compose with the AND tag filters, and clearing the query preserves the selected tags;
- the no-results state is localized and offers `Clear search`; punctuation-only input is treated as an
  empty query via token-based `hasSearchTerms` while the raw field text and clear icon remain;
- the search field exposes `R.string.notes_search_hint` as its semantics content description and keeps
  the stable `notes_search_field` test tag; `HomeSearchTest` asserts the description;
- repository observation updates results while a query and tag selection are active, without writing
  query state to storage;
- EN/ES copy is complete and `HomeSearchTest` drives query entry, filtering, clearing and no-results.

## Findings by severity

After the revise repairs, no Critical, High, or acceptance-blocking Medium findings remain. The
following Low, non-blocking documentation/test-precision notes were recorded:

1. `ARCHITECTURE.md` qualifies note order as repository order without explicitly limiting that
   sentence to the no-query case; the following bullet documents search ranking. Optional wording fix.
2. `NoteListBuilder` KDoc says "one O(n + m) pass"; with a query, ranking adds tokenization and a
   stable sort. Optional wording fix.
3. The spec's pixel-evidence sentence describes `#EAEDFF`/`#1E293B` as "in the search field" while the
   counts include note-card surfaces on the same token; the color-presence claim is true. Optional
   wording fix.
4. `NoteSearchTest.matchingIgnoresCaseAndSpanishDiacriticsOnBothSides` proves note-side diacritics
   against unaccented lowercase queries; it does not directly assert an accented query against
   unaccented note text. Optional rename or extra assertion.
5. `PROGRESS.md` next-ready list was not exhaustive; `feature_list.json` remains the source of truth.

None of these affect behavior, verification, or acceptance.

## Security assessment

Feature-scoped review per `references/security-checklist.md`: no blocking or notable findings. Search
is local and in-memory over already-observed active notes; there is no network, AI, embedding, model,
account, secret, file I/O, upload, or new dependency/permission. Query text is rendered by Compose
`Text` with resource format arguments, not evaluated as SQL/HTML/URL/path, so there is no injection
sink. Tag text, deleted notes, settings and AI provenance remain outside scope. Query state is
session-scoped memory only; it is not persisted, logged, or sent anywhere, and Auto Backup stays
disabled.

## Documentation / harness assessment

`ARCHITECTURE.md`, `docs/technical-discovery.md` and `docs/risks-and-open-questions.md` describe the
shipped search ownership, local lexical ranking, non-goals, and the main-thread rescoring risk
consistently with the code. `AGENTS.md` and `CONSTRAINTS.md` correctly remain unchanged. `init.sh`
remains the non-blocking `gradlew --version` + `assembleDebug` gate and passes. `feature_list.json`
and `PROGRESS.md` record the final 95/17/19 evidence and the independent acceptance. The spec,
feature sources, tests, EN/ES strings, search vector, screenshot references, validation record and
harness updates are untracked/modified and are included in the single local feature commit.

## Post-acceptance change (2026-11-09): search-as-you-type prefix matching

The acceptance above covers the original exact-token contract. A reported UX defect (typing `stre`
for a note containing `strength` immediately showed the no-results state) required changing the
match contract: each query term now matches when it is a prefix of a title or body token. The change
keeps AND term composition, title/body scoring, phrase boosts, and stable updated-at ties, and it
still rejects inner fragments (`trength`) and over-long queries (`strengths`). `NoteSearchTest` now
has 8 tests, `NoteListBuilderTest` 14, and `HomeSearchTest` 3 with a `stre` → `ngth` scenario. The
post-rebase verification recorded in `PROGRESS.md` Session 020 is `./init.sh` green, unit 17 suites /
115 tests / 0 failures, screenshot 19 previews / 0 failures, and connected 19 tests / 0 failures.

Because this changes previously validated behavior, `feature_list.json` was reset from `accepted`
to `passing`; independent revalidation of the prefix behavior is required before acceptance is
restored. The PR stays open.

## Revalidation (2026-11-09): prefix contract — **accept**

An independent `feature-validator` subagent revalidated commit `953bf9f` against the updated spec
and returned **accept**, with 0 Critical, High, or Medium findings.

Checks actually run or inspected:

| Check | Result |
| --- | --- |
| `./init.sh` | pass — `BUILD SUCCESSFUL`, `Baseline verification passed.` |
| `:app:testDebugUnitTest --rerun` | pass — 17 suites / 115 tests / 0 failures / 0 errors; `NoteSearchTest` 8, `NoteListBuilderTest` 14 |
| `:app:testDebugScreenshotTestDefaultTestSuite` | pass — 19/19 previews, 0 failed; search previews `diffPercent 0.0` |
| Connected XML inspection | pass — 19 tests / 0 failures / 0 errors, `HomeSearchTest` 3 including `typingAPartialWordKeepsMatchingNotesInsteadOfShowingNoResults` |
| `git diff --check` | clean |

The connected suite was not rerun during revalidation because the emulator was stopped and the
recorded XML is fresh from this commit's verification. The validator confirmed that prefix matching
satisfies the search-as-you-type scenario, preserves AND terms, title/body scoring, phrase boosts,
stable ties, punctuation-only `hasSearchTerms`, and clear/empty behavior, rejects inner fragments
and over-long queries, and drops no note that matched under exact tokens. Scope, security, and
documentation were clean.

Non-blocking Low notes (not acceptance gates):

1. `ARCHITECTURE.md`'s empty-state sentence mentions `Clear filters` but not the query-specific
   `Clear search` action; the adjacent search bullet is accurate.
2. No direct body-token prefix assertion exists (e.g. body `Progressive`, query `prog`); the same
   helper is applied symmetrically to title and body tokens.
3. "Full-phrase occurrence" could be read as word-bounded, while the bonus uses a contiguous
   normalized substring that may occur inside a longer token.

`feature_list.json` status is now `accepted`; PR #10 stays open and is not merged.
