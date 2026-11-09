# Feature Implementation Spec: Search notes from the home screen

## Source Feature

- `id`: `home-search`
- `area`: `search`
- `depends_on`: `note-editor-crud`, `tag-management-and-filtering`
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

- `feature-spec` — scope, repository research, and acceptance contract.
- `feature-implementer` — implementation, self-verification, and durable state.
- No search-specific skill exists under `.agents/skills/`.

## Goal

Let the user search active note titles and Markdown bodies from Home. Search runs locally as note data changes, ranks lexical matches with title hits above body-only hits, and composes with the existing AND tag filters. The original updated-at order breaks score ties.

Search is ordinary notes-library search. It does not use embeddings, ask an LLM, access the network, or change note content.

## Non-Goals

- Semantic or hybrid retrieval, chunk search, BM25 infrastructure, or Ask AI behavior.
- Search in tags, AI provenance, deleted notes, or settings.
- Persisting the query across process death or adding a separate search route.
- Query history, suggestions, highlighting, or pagination.

## Job Story

When I have several notes in my library, I want to search their titles and bodies while keeping my tag filters active, so I can quickly reopen the most relevant note.

## Users And Permissions

- The local device user can search active notes. No account, permission, network access, or external service is involved.

## Acceptance Scenarios

### Title and body ranking

Given active notes with query terms in titles and bodies,
When the user enters a non-empty query,
Then only matching notes remain and title matches rank ahead of body-only matches; equal scores keep repository updated-at order.

### Multiple query terms

Given notes where only some contain all query terms,
When the user enters multiple words,
Then a note matches only when every normalized query term is a prefix of a token in its title or body.

### Search while typing

Given an active note whose title or body contains the word "strength",
When the user types "stre" and then completes the word,
Then the note stays visible and the no-results state does not appear while the shorter prefix still matches.

### Combined tag filters

Given a query result set and one or more selected tag filters,
When the user keeps the filters selected,
Then results must satisfy both the lexical query and every selected tag (AND).

### Empty and clear states

Given active notes but no note matches the current query and tags,
When results render,
Then Home displays a localized no-results state and a clear action; clearing the query restores results consistent with the still-selected tags, and clearing filters continues to work as before.

### Live updates and privacy

Given the user is on Home,
When notes are created or edited, the visible search results update from repository observation; no search query or note text leaves the device.

## Repository Research

### Files Inspected

- `feature_list.json` — feature contract and accepted dependencies.
- `PROGRESS.md` — current harness state; this worktree already passed `./init.sh` before implementation.
- `ARCHITECTURE.md` — Notes UI/feature/domain boundaries and state ownership.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesViewModel.kt` — combines active notes, tags, and note-tag links.
- `app/src/main/kotlin/com/thoughts/app/feature/notes/NotesUiState.kt` and `NoteListBuilder.kt` — immutable rendered content and AND tag semantics.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesScreen.kt`, `NotesRoute.kt`, `TagFilterRow.kt` — stateless screen, route callbacks, and current filter placement.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/NotesViewModelTest.kt` and `NoteListBuilderTest.kt` — unit test conventions and existing filtering coverage.
- `app/src/androidTest/kotlin/com/thoughts/app/notes/TagManagementTest.kt` — current filter-empty UI coverage.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml`, and `DESIGN.md` — localization and search-field design.

### Existing Patterns To Follow

- Keep search transformation pure and deterministic in `feature/notes`; keep Compose UI stateless and pass callbacks through `NotesRoute`.
- Keep `notes` as the complete active-note list and derive `visibleNotes` from query plus AND tag selection.
- Use repository order (`updatedAt` descending) as stable tie-breaker.
- Use Material 3, local vector drawables, EN/ES resources, semantics/content descriptions, and 48 dp interaction targets.

### Current Gaps

- There is no search state, matching/ranking helper, search field, or search UI test.
- No dedicated search skill or persistent Compose screenshot/e2e requirement is present.

## Technical Approach

- Add a pure function in `feature/notes` that tokenizes the query and note title/body using Unicode letters and digits, lowercases with `Locale.ROOT`, strips combining marks for Spanish accent-insensitive matching, and requires every distinct query term to be a prefix of at least one title or body token. Prefix matching keeps results visible while the user is still typing a word. A punctuation-only query is equivalent to an empty query.
- Rank matches deterministically: title term matches score higher than body matches; a normalized full-phrase occurrence adds a title/body boost. Stable sorting preserves the input updated-at order for ties. Keep the scoring constants private and document them in tests.
- Add query text to `NotesUiState` and a session-scoped `MutableStateFlow` in `NotesViewModel`. Recompute the list with the existing repository observation and selected tag IDs; query updates must not write to repositories.
- Add a localized filled search field below the large top app bar and above tag chips. Include Search keyboard semantics, an accessible clear button shown only for non-empty input, and a stable test tag.
- Adapt the active-but-empty state to explain that no notes match the search/filter combination and provide a localized clear-search action. Clearing search does not clear tags; retain the existing clear-filters action for tag-only filtering.

## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/feature/notes/NoteSearch.kt` — pure tokenization, matching, scoring, and stable ordering.
- `NotesViewModel.kt`, `NotesUiState.kt`, `NoteListBuilder.kt` — query state and combined filtering/ranking.
- `app/src/main/kotlin/com/thoughts/app/ui/notes/NotesRoute.kt`, `NotesScreen.kt` — callback wiring, search field, no-results state.
- `app/src/main/res/drawable/ic_search.xml` — local search icon.
- `app/src/main/res/values/strings.xml`, `values-es/strings.xml` — localized search labels and empty states.
- `app/src/test/kotlin/com/thoughts/app/feature/notes/NoteSearchTest.kt`, `NoteListBuilderTest.kt`, `NotesViewModelTest.kt` — ranking, multi-term, accent, query/tag composition, and clear behavior.
- `app/src/androidTest/kotlin/com/thoughts/app/notes/HomeSearchTest.kt` — observable UI search and empty state, if existing test harness allows direct query entry.
- `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md` — update only where the shipped search behavior or resolved risks require it.

## Visual Design Impact

- UI involved: yes.
- Design source: `DESIGN.md` and the existing Notes screen.
- Screens or states affected: Home search field, matching list, no-results state, search combined with tag filters.
- New design artifact required: no; use the existing filled pill search pattern.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update — document search state ownership and pure local ranking in Notes.
- `CONSTRAINTS.md`: not needed — no new durable MUST/MUST NOT rule is expected.
- `AGENTS.md`: not needed — workflow and startup rules do not change.
- `docs/technical-discovery.md`: update — describe lexical Home search separately from AI retrieval.
- `docs/risks-and-open-questions.md`: update — resolve the Home-search ranking question if the selected scoring behavior addresses it.

## Implementation Plan

1. Implement pure query tokenization, matching, scoring, and unit tests.
2. Compose search query with active notes and existing tag selection in the feature state.
3. Add localized Home search and clear/no-results interactions with UI coverage.
4. Update architecture/discovery notes and record verification evidence.

## Implementation Tasks

- [x] Add deterministic bilingual lexical search and unit tests for title/body ranking, all-term matching, punctuation, and accents.
- [x] Add prefix matching plus unit/UI regression coverage so typing a partial word never shows the no-results state while it still matches.
- [x] Combine query results with the existing AND tag filters and test query changes, live repository updates, and clear behavior.
- [x] Add accessible localized Home search and matching/empty UI tests.
- [x] Update durable architecture/discovery docs and harness evidence.

## Implementation Notes

- `NoteSearch.hasSearchTerms(query)` uses the same tokenizer as ranking. The raw query stays in the
  field and the trailing clear icon still appears for non-empty input, but only token-bearing text
  switches the no-results state to search copy and the `Clear search` action. `NoteListContent` and
  `NotesUiState` therefore carry both `searchQuery` and `hasSearchTerms`.
- The filled search field passes explicit `TextFieldDefaults.colors(...)`: focused/unfocused/disabled
  containers use `surfaceContainer` (DESIGN.md input-container token), indicators are transparent to
  keep the pure pill, and text/placeholder/icon/cursor colors stay on `onSurface`,
  `onSurfaceVariant` and `primary`. Text and cursor colors are not left to Material defaults.
- The field also exposes `R.string.notes_search_hint` as its semantics content description while
  keeping the stable `notes_search_field` test tag.
- Rescoring per keystroke is synchronous on the main dispatcher; the scale risk and mitigation are
  recorded in `docs/risks-and-open-questions.md` and `ARCHITECTURE.md`.
- Match terms against token prefixes (`token.startsWith(term)`) rather than exact tokens. A query for
  `stre` therefore keeps a note containing `strength` visible, which removes the premature no-results
  state reported during search-as-you-type. Terms still compose with AND, do not match inner
  fragments (`trength`), and do not match longer queries (`strengths`). Scores are unchanged: a term
  that prefix-matches a title token scores `TITLE_TERM_SCORE`, and a body token scores
  `BODY_TERM_SCORE`; the phrase bonus still requires a contiguous normalized phrase.

## Verification Plan

- `bash scripts/gw.sh :app:testDebugUnitTest` — pure ranking and ViewModel composition tests pass.
- `bash scripts/gw.sh :app:connectedDebugAndroidTest` — focused Home UI test proves query entry, result visibility, no-results, and query/tag composition.
- `bash scripts/gw.sh :app:testDebugScreenshotTestDefaultTestSuite` — existing screenshot suite remains green; add a stable preview/reference only if the new Home search state merits one.
- E2E: no separate E2E harness exists; Compose instrumented UI coverage is the appropriate flow-level check.
- `./init.sh` — non-blocking baseline build passes after the feature changes.

## Evidence To Capture

- `./init.sh`: “Baseline verification passed.”, `BUILD SUCCESSFUL`.
- `:app:testDebugUnitTest --rerun`: 17 suites, 115 tests, 0 failures, 0 errors, including `NoteSearchTest` (8), `NoteListBuilderTest` (14) and `NotesViewModelTest` (17).
- `:app:connectedDebugAndroidTest`: 19 tests, 0 failures, 0 errors on the Gradle-detected API 37 AVD; includes the 3 `HomeSearchTest` scenarios, among them typing `stre` and completing the word without a no-results flash.
- `:app:updateDebugScreenshotTestDefaultTestSuite` and `:app:testDebugScreenshotTestDefaultTestSuite`: successful; 19 reference previews present, including search results light/dark and the search empty state.
- Pixel audit of the search references: 0 px of `#E6E0E9` and `#36343B`; `#EAEDFF` in the light search field (462,891 / 133,149 px) and `#1E293B` in the dark search field (462,718 px).
- Final `feature_list.json` status `accepted`; the independent validator accepted the prefix contract on revalidation with 0 Critical/High/Medium findings.

## Validator Checklist

- [ ] Query matching only inspects active note title/body and stays local.
- [ ] Every distinct term must prefix-match a title or body token; title hits rank above body-only hits; ties preserve updated-at order.
- [ ] Typing a partial word keeps notes with longer words visible instead of showing the no-results state.
- [ ] Search composes with AND tag filters and clear-query preserves selected tags.
- [ ] Home search and empty state are localized, accessible, and covered by UI tests.
- [ ] Required verification evidence and durable docs are present.
- [ ] No AI, network, tags-as-text, or adjacent feature scope was added.
