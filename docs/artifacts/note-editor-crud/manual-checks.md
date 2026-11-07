# note-editor-crud manual checks

Captured on `emulator-5554` (API 37) without wiping or reconfiguring the AVD.

## Editor and IME

- The editor is full-screen: the app bottom bar is absent while `NoteEditor(noteId)` is visible and
  returns, with Notes selected, after back.
- Title and body fields sit above the formatting toolbar; the toolbar stays above the IME instead of
  being covered. See `editor-groceries-ime.png` and `editor-ime-fixed.png`.
- Toolbar actions (bold, italic, bulleted list, checklist, link) insert Markdown into the body; the
  preview toggle renders the read-only Markdown view.

Artifacts: `editor-open.xml`, `editor-groceries.png`, `editor-groceries-ime.png`,
`editor-ime.png`, `editor-ime-fixed.png`, `editor-insets-fix-ime.xml`, `window-dump-ime.txt`.

Note: two raw `dumpsys input_method` captures (~2 MB each) were removed from the repository to avoid
committing large machine dumps; the screenshots and window dumps above are the retained evidence.

## Back handling

- Top-bar back and system back both flush the pending edit before the editor pops.
- `after-system-back.png` / `after-system-back.xml` show the Notes list after a system back.

## Delete, undo and expiry

- Deleting a card removes it from the list and shows an indefinite snackbar with Undo.
- Undo restores the note at the same position; expiry or snackbar dismiss purges it.
- The instrumented `deleteUndoRestoresAndExpiryPurges` test is the deterministic proof; JVM
  `NotesViewModelTest` covers the same window with virtual time.

## Process restart

- `process-restart.png` / `process-restart.xml` show the saved note ("Groceries") after
  `adb shell am force-stop com.thoughts.app` followed by `am start -W -n com.thoughts.app/.MainActivity`.
