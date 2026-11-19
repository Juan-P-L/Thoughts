# Feature Implementation Spec: Accessibility and design pass

## Source Feature

- `id`: `accessibility-and-design-pass`; area: quality; planning status: `not_started`.
- Dependencies accepted: `app-navigation-shell`, `note-editor-crud`, `home-search`, `transform-note-selection`, `ask-ai-chat-ui`.
- Source: `feature_list.json`; base `87a39696b55242b4cde67e200ee1967f8c09fce8`; issue #48.

## Goal

Make retained MVP screens usable with screen reading, large text and narrow widths while preserving the quiet Material3 emerald design. Audit existing behavior and repair concrete accessibility defects; keep manual TalkBack evidence distinct from automated checks.

## Non-Goals

- New screens, navigation redesign, tablet/two-pane layouts, theme preferences, saved-note provenance UI or saving Ask answers.
- Model downloads/inference, model quality, exhaustive device/locale combinations, benchmarking or a general design rewrite.
- Replacing manual screen-reader validation with semantics assertions or claiming all accessibility is proved by a scanner.

## Job Story / Users And Permissions

When I use large text or TalkBack, I want to read notes and reach every core action, so I can use the app independently. The existing sole owner uses the same local flows; no permissions, accounts or network behavior change.

## Relevant Skills

- `.agents/skills/android-cli/SKILL.md`: device inventory, selected-device layout and screen inspection.
- `.agents/skills/edge-to-edge/SKILL.md`: preserve correct screen/IME/system-bar inset ownership while fixing constrained layouts.
- Role skills: `feature-spec`, `feature-implementer`, `feature-validator`.
- No adaptive tablet framework or AI runtime changes are required.

## Acceptance Scenarios

### 1. Core actions and labels

Given Notes, Editor, Transform selection/result, Ask AI, Setup or Settings,
when actions and fields are inspected through the accessibility tree,
then every enabled interactive target has an understandable accessible name, role/state and reachable action; active touch regions are at least48dp without overlapping neighboring actions.
Editor title/body remain identifiable after text is entered. Repeated note actions identify their note when needed. Long tag/source names remain accessible in full even when visually truncated. Decorative icons do not create duplicate focus stops.

### 2. Narrow width, large text and keyboard

Given320dp portrait at normal,1.3x and2x font scale,
when a user reads/edits a note, selects notes, reviews a summary, asks/stops a question or visits Setup/Settings,
then text/actions remain readable and reachable by scrolling or intentional wrapping; no control overlaps or becomes a tiny touch target.
Keyboard opening must leave the editor/composer and its relevant actions reachable. Constrained landscape gets a focused smoke; no broad responsive redesign.

### 3. State and announcements

Given selected notes/tags, missing models, index failure, streaming or completion/error,
when states change,
then text/icon/state semantics identify them independently of color. TalkBack announces useful progress, completion and errors without announcing every generated token. Stop, Retry and setup routes remain reachable.

### 4. Contrast and visual design

Given the actual light/dark color pairs used on retained screens,
when enabled text/icons and selection/readiness/error states are checked,
then body text meets4.5:1 and large text/icons3:1. Disabled controls are distinguished appropriately; decorative/disabled colors are not misreported as actionable contrast failures.
Keep the emerald/sky-cyan roles, tonal surfaces and Material3 shapes. Correct a token only if measured contrast or actual scanner evidence requires it; record any DESIGN.md adjustment.

### 5. Scanner and genuine TalkBack review

Given the final app and deterministic fixtures,
when scanner checks and a manual TalkBack walk-through cover core flows,
then findings are fixed or explicitly explained and the review records exact device/revision/settings and observed focus, spoken labels/order, activation and announcements.
Automated accessibility checks supplement this evidence. A manual pass cannot be recorded without actual TalkBack use/listening. If unavailable to the agent, prepare the final reviewable app and a short repeatable checklist, then request that specific human check; leave the feature non-passing until the required result arrives.

## Repository Research

### Files Inspected

- `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, discovery/domain/risk/technical docs, `DESIGN.md`.
- `ui/notes/NoteEditorScreen.kt`: BasicTextField title/body have placeholder decoration but no explicit persistent labels; fixed horizontal formatting row and word/save status row need constrained-width review.
- `ui/notes/NoteCard.kt`, `TagFilterRow.kt`: card titles/excerpts truncate; nested delete names are generic; tag selection has explicit icon/state, Material chips supply interaction semantics.
- `ui/transform/SelectableNoteRow.kt`: whole-row toggleable checkbox with merged semantics already implemented.
- `ui/transform/TransformPromptScreen.kt`: polite status/error live regions; verify completed draft announcement without per-token spam and long-source layout.
- `ui/askai/AskAiScreen.kt`: merged message semantics, source-expanded state and polite final feedback already exist; composer Row and top clear action need narrow/large-font review.
- `ui/ai/AiSetupScreen.kt`, `ModelPackRow.kt`, `AiReadinessSummary.kt`, `LicenseAcceptanceSection.kt`: existing setup/readiness controls, pack progress and checkbox semantics.
- `ui/settings/SettingsScreen.kt`: scrollable content, minimum-height retry/cancel actions and polite progress already exist.
- `ui/theme/Color.kt`, `Theme.kt`, `ui/shell/AppBottomBar.kt`: fixed light/dark palette; defaults fill some Material roles, so audit actual rendered pairs.
- Existing `screenshotTest/.../NotesScreenshotTest.kt`, `SettingsScreenshotTest.kt` and preview inventory: normal/dark and some320dp/1.3x/2x coverage exists, but no consistent seven-screen matrix.
- `androidTest/.../askai/AskAiTest.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml`: Compose/Espresso instrumented infrastructure exists; no scanner test dependency yet.

### Available Tooling / Gaps

Read-only inventory found physical phone7ab30a4b and emulator5554; device assignment must be explicit before use. TalkBack package `com.google.android.marvin.talkback` is installed on5554; standalone Accessibility Scanner was not found. `android.exe` is available in SDK platform-tools. No device state was changed by planning.
Do not infer spoken correctness from a UI dump. Use installed Scanner if available on selected device, or explicitly record an actual supported automated Accessibility Test Framework scanner audit with its scope and limitations; preserve manual TalkBack as a separate gate. Confirm compatible test dependency/API from official primary docs only if adding one.

## Technical Approach

1. Build a small audit matrix for retained screens, roles/actions/state, target dimensions, actual contrast pairs and constrained layouts. Reuse existing deterministic UI state builders/test activities; no native model dependency.
2. Fix persistent field labels, contextual repeated actions and missing state/announcement semantics only where inspection/tests show gaps. Prefer Material semantics; avoid duplicated content descriptions that hide editable text or actions.
3. Use wrapping/adaptive vertical arrangements or scrolling for concrete collisions; preserve48dp interactive bounds and existing IME/inset ownership. Do not shrink text/touch targets to force fit.
4. Add focused Compose accessibility checks (real scanner framework when compatible), assertions for labels/roles/states/target bounds, and critical actions under large text. Scanner exceptions need specific reason, never a broad ignore-all.
5. Add screenshot previews for320dp/1.3x and2x across seven core surfaces, covering key long content/failure/streaming states with a bounded set. Inspect generated images visually; compare existing references and commit intentional reference changes.
6. Prepare deterministic final app/fixtures for scanner and TalkBack. Record restore/cleanup steps; preserve user notes, model state and device accessibility/font/density settings.

## Expected File Changes

- `ui/notes`, `ui/transform`, `ui/askai`, `ui/ai`, `ui/settings`, `ui/shell`: only measured accessibility/layout fixes; shared helper only if it reduces repeated policy.
- `values/strings.xml`, `values-es/strings.xml`: localized persistent labels or state announcements.
- `ui/theme/Color.kt`/`Theme.kt`, `DESIGN.md`: only if actual contrast audit demonstrates a required correction.
- Focused `androidTest/.../accessibility` plus existing test fixtures/activities as needed; `app/build.gradle.kts`/version catalog only for compatible test-only scanner support.
- `screenshotTest/...` previews and intentional changed references.
- `docs/specs/accessibility-and-design-pass.md`, `docs/validations/accessibility-and-design-pass.md`, `PROGRESS.md`, selected feature evidence/status.

## Visual Design Impact

All seven retained screens may receive small layout/semantics corrections. Existing DESIGN.md remains visual authority; no new asset or redesign. Deferred provenance and answer-save references in older design text remain superseded by current AGENTS scope.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update only if a reusable accessibility/test boundary is introduced; otherwise not needed.
- `CONSTRAINTS.md`: no new file or duplicate rules; existing DESIGN/AGENTS suffice.
- `AGENTS.md`, `init.sh`: no workflow change needed; init remains non-blocking version/build gate.
- `DESIGN.md`: update only actual corrected design tokens/patterns, not a duplicate test report.
- `docs/risks-and-open-questions.md`: close only evidenced accessibility gaps; retain physical/model/final gates.
- `PROGRESS.md`, `feature_list.json`, validation record: accurate checks and manual/scanner scope; no unsupported acceptance.

## Implementation Plan / Tasks

- [ ] Audit actual semantics, bounds/contrast and constrained layouts with deterministic states.
- [ ] Repair concrete issues with localized copy and existing component patterns.
- [ ] Add focused accessibility scanner/semantics tests and screenshot configurations.
- [ ] Execute automated checks, inspect screenshots, then complete scanner/TalkBack walk-through.
- [ ] Clean fixtures/restore device settings and record fresh evidence; independent validator next.

## Verification Plan

- Startup baseline PASSED21s: `timeout600 ./init.sh`; raw `C:/Users/JP/AppData/Local/Temp/thoughts-accessibility-baseline.log`, base above. Ignored local.properties copied; process-only known trusted-certificate store used, no global/source changes.
- All Gradle calls: Git Bash `timeout600 bash scripts/gw.sh <tasks> > <log> 2>&1`.
- Run focused connected accessibility/core-flow tests via `:app:connectedDebugAndroidTest` class filter with exclusive inventoried `ANDROID_SERIAL` and matching `-Pandroid.injected.device.serial`; actual scanner findings must be captured.
- Run `:app:testDebugUnitTest :app:lintDebug`; add a meaningful contrast regression only for chosen actual scheme pairs (not assertions that just mirror constants).
- Screenshot task `:app:updateDebugScreenshotTestDefaultTestSuite` for intentional new/fixed references, visually inspect the bounded matrix, then `:app:testDebugScreenshotTestDefaultTestSuite` comparison. Reuse existing unchanged references; no separate assemble if required tasks compile app.
- Manual TalkBack: Notes search/filter/open/delete-with-undo; Editor identify populated fields/edit/tag/format/preview; Transform select/deselect/continue; summary result/Stop/Retry/save; Ask composer/Stop/completion/source disclosure/open; Setup checkbox/license/download-disabled-or-cancel; Settings counts/reindex/cancel/retry/navigation. Use fakes for AI lifecycle, no actual download. Record what was genuinely exercised and any skipped state.
- Confirm320dp at1.3x/2x critical actions, at least one constrained landscape+keyboard smoke, light/dark contrast and textual selected/error/readiness indicators.
- Restore font/density/accessibility settings and remove owned fixtures. No user data wipe.

## Evidence To Capture

Final source revision/fingerprint; exact commands/raw XML/logs/counts; scanner name/version/configuration and findings; contrast pairs/ratios; screenshot matrix paths and visual review; TalkBack version/device/locale/settings and observed manual results; restored settings/fixtures. Missing manual evidence is an explicit pending gate, never a synthetic pass.

## Validator Checklist

- [ ] All five scenarios have appropriate fresh evidence; manual TalkBack actually occurred.
- [ ] Labels survive populated fields; selected/expanded/error states and48dp bounds are correct.
- [ ]320dp/1.3x/2x screenshots visually reviewed; keyboard/landscape action reachability checked.
- [ ] Scanner ran with transparent scope; no broad disabled checks or inferred spoken result.
- [ ] Actual palette pairs meet thresholds; state is not color-only; token streaming is not announced repeatedly.
- [ ] MVP scope, primary data and device settings preserved; docs/harness accurately report state.
## Implementation evidence (2026-11-20; manual gate pending)

- Final source: 421files SHA25659e0e33c1963a7c0744dbb42338379170d112509a5cfc160f0f995becc005aa9. Canonical app/src algorithm: ordinal-sorted repository-relative slash paths, each path+TAB+lowercase SHA256(file)+LF, UTF8-noBOM; hash concatenation.
- Final host gate: Temp/thoughts-accessibility-final4.log, assembleDebug for human fixture packaging,482 JVM/0 failures/errors/1 existing skip,72 screenshot comparisons/0fail, lint0errors/20warnings (6pre-existing source +14dependency version notices). Raw XML under app/build/test-results/testDebugUnitTest and app/build/intermediates/debug/testDebugScreenshotTestDefaultTestSuite/results.
- Device gate: Temp/thoughts-accessibility-final3.log; app/build/outputs/androidTest-results/connected/debug/TEST-Thoughts_Test(AVD) - 17.xml:8tests/0fail/errors/skips. Seven default ATF root audits (NoteCard, populated editor, empty Transform/gate, completed summary, completed Ask/missing gate, initial Setup, initial Settings), plus real landscape+2x editor/visible IME/scroll-to-body/format-button smoke. Scanner coverage is these rendered states/visible nodes; not every offscreen control or manual focus order.
- Android17/API37 emulator5554 exclusively; physical phone untouched. Host font1.0,1080x2424/density420 and disabled accessibility-services unchanged. Landscape is activity-scoped; IME closed by test, fixtures stateless and no stored notes cleared. Actual model packs/inference not used.
- Official Compose ATF integration: https://developer.android.com/develop/ui/compose/accessibility/testing, ui-test-junit4-accessibility1.12.1 (BOM), ATF4.1.1. No suppressions. Initial scanner failed before checks because MediaPipe Guava27 lacks buildOrThrow; debug-only Guava31.1 resolves it. Initial strict40dp visual-bounds assertion fixed by explicit48dp editor controls. Final scanner passes. Initial preview name1.3x caused filename collision;1-3x fixes unique14matrix references. Earlier failures retained in thoughts-accessibility-{build,final,scanner,scanner2}.log.
- Fourteen matrix images visually inspected at320dp1.3x/2x, plus existing normal/dark references. Text/actions fit or have existing scrollable content. Final editor fixed dock/scrollable content and Ask full-width field inspected. No token-by-token live region; existing completion/error regions retained.
-12actual contrast pairs pass; dark secondary/high surface improved4.038 to5.090. Light selected4.549 retained unchanged.
- Human review target: final app/build/outputs/apk/debug/app-debug.apk installed on5554. Launch: adb -s emulator-5554 shell am start -n com.thoughts.app/.accessibility.AccessibilityReviewActivity. Top Review fixture selector exposes Notes,Editor,Selection,Summary,Ask AI,Setup,Settings with in-memory fake lifecycle. Download and Save are simulations, no personal data/native generation. Fixture is debug-only.
- Manual TalkBack is PENDING. Version17.0.0.889642762 installed; agent has not listened and claims no manual pass. Human should check named populated title/body and delete context; traversal/activation/search/undo; selected notes; Summary Retry→Stop and Retry→4s completion→save; Ask compose→Ask→Stop or4s completion→Sources→source; Setup checkbox and simulated download/cancel; Settings reindex/cancel/back. Verify useful terminal announcements without per-token spam. Restore TalkBack settings afterward. Record device/revision/locale/font and findings; feature remains in_progress until result and independent validator.
## Manual result and independent acceptance (2026-11-20)

Owner answered Todo ok to the prepared emulator5554 TalkBack review checklist. This is human-reported review of the final fixture, not agent listening. No manual error injection is claimed; existing code/test evidence covers retained error regions. Independent validator ACCEPT; source fingerprint unchanged. Earlier pending statements above describe the pre-review handoff.
