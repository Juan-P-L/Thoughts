---
name: Thoughts
description: Calm, private, local-first notes with on-device AI
designAssets:
  sourceOfTruth: []
  references:
    - path: docs/design/concepts/stitch/stitch-design-reference.md
      role: Stitch palette, typography, and shape reference
      status: inspiration
    - path: docs/design/concepts/stitch/
      role: Screen concepts and full flow references
      status: inspiration
  generatedConcepts: []
colors:
  primary: "#006948"
  on-primary: "#FFFFFF"
  primary-container: "#00855D"
  on-primary-container: "#F5FFF7"
  secondary: "#006C4E"
  tertiary: "#006194"
  on-tertiary: "#FFFFFF"
  background: "#FAF8FF"
  surface: "#FAF8FF"
  surface-container-low: "#F2F3FF"
  surface-container: "#EAEDFF"
  surface-container-high: "#E2E7FF"
  on-surface: "#131B2E"
  on-surface-variant: "#3D4A42"
  outline: "#6D7A72"
  outline-variant: "#BCCAC0"
  error: "#BA1A1A"
  on-error: "#FFFFFF"
  dark-background: "#0F172A"
  dark-surface: "#0F172A"
  dark-surface-container: "#1E293B"
  dark-surface-container-high: "#334155"
  dark-on-surface: "#E2E8F0"
  dark-on-surface-variant: "#A9B7CB"
  dark-primary: "#68DBA9"
  dark-on-primary: "#003825"
  dark-tertiary: "#93CCFF"
  dark-on-tertiary: "#001D31"
  dark-outline: "#8899A6"
typography:
  display-lg:
    fontFamily: "Roboto Flex"
    fontSize: 57sp
    fontWeight: "400"
    lineHeight: 64sp
    letterSpacing: -0.25sp
  headline-lg:
    fontFamily: "Roboto Flex"
    fontSize: 32sp
    fontWeight: "500"
    lineHeight: 40sp
  headline-lg-mobile:
    fontFamily: "Roboto Flex"
    fontSize: 28sp
    fontWeight: "600"
    lineHeight: 36sp
  headline-md:
    fontFamily: "Roboto Flex"
    fontSize: 24sp
    fontWeight: "500"
    lineHeight: 32sp
  title-lg:
    fontFamily: "Roboto Flex"
    fontSize: 22sp
    fontWeight: "600"
    lineHeight: 28sp
  title-md:
    fontFamily: "Roboto Flex"
    fontSize: 16sp
    fontWeight: "600"
    lineHeight: 24sp
    letterSpacing: 0.15sp
  body-lg:
    fontFamily: "Roboto Flex"
    fontSize: 16sp
    fontWeight: "400"
    lineHeight: 24sp
    letterSpacing: 0.5sp
  body-md:
    fontFamily: "Roboto Flex"
    fontSize: 14sp
    fontWeight: "400"
    lineHeight: 20sp
    letterSpacing: 0.25sp
  body-sm:
    fontFamily: "Roboto Flex"
    fontSize: 12sp
    fontWeight: "400"
    lineHeight: 16sp
    letterSpacing: 0.4sp
  label-lg:
    fontFamily: "Roboto Flex"
    fontSize: 14sp
    fontWeight: "500"
    lineHeight: 20sp
    letterSpacing: 0.1sp
  label-md:
    fontFamily: "Roboto Flex"
    fontSize: 12sp
    fontWeight: "500"
    lineHeight: 16sp
    letterSpacing: 0.5sp
rounded:
  sm: 8dp
  md: 16dp
  lg: 24dp
  xl: 32dp
  sheet: 32dp
  full: 9999dp
spacing:
  xs: 4dp
  sm: 8dp
  md: 12dp
  lg: 16dp
  xl: 24dp
  xxl: 32dp
  margin: 16dp
  margin-tablet: 24dp
components:
  note-card:
    backgroundColor: "{colors.surface-container}"
    rounded: "{rounded.lg}"
    padding: "{spacing.lg}"
  primary-button:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.on-primary}"
    rounded: "{rounded.full}"
    height: 48dp
  ai-action:
    backgroundColor: "{colors.tertiary}"
    textColor: "{colors.on-tertiary}"
    rounded: "{rounded.full}"
    height: 48dp
  tag-chip:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.on-surface-variant}"
    rounded: "{rounded.full}"
    height: 32dp
  ai-badge:
    backgroundColor: "{colors.surface-container-high}"
    textColor: "{colors.tertiary}"
    rounded: "{rounded.full}"
    height: 24dp
---

# Design Direction

## Overview

Thoughts should feel like a quiet, dependable place for private thinking. The interface is a calm Material 3 notes app first; AI appears as a precise, secondary capability woven into capture, selection, and search. Emerald is the product's anchor; a cool sky-cyan marks AI actions so users always know when the model is involved. Nothing in the UI should imply a cloud account, a remote model, or automatic synchronization.

The Android launcher icon uses a white folded note with a T on primary emerald. Its monochrome layer uses the same mark for themed launchers.

## Existing Design Assets

| Asset | Role | Authority | Notes |
| --- | --- | --- | --- |
| `docs/design/concepts/stitch/stitch-design-reference.md` | Stitch "Fluid Emerald M3 Notes" palette, typography, shapes | Inspiration only | Source for the emerald and typography direction. Do not copy its fictional cloud/Gemini claims. |
| `docs/design/concepts/stitch/transform-synthesis.png` | Transform prompt and synthesis concept | Inspiration only | Use selected-context presentation and on-device reassurance; deferred preset controls are excluded from the MVP. |
| `docs/design/concepts/stitch/note-editor.png` | Editor with AI toolbar | Inspiration only | Use the title/body rhythm and the AI toolbar placement; simplify the media and cloud-sync elements. |
| `docs/design/concepts/stitch/ask-ai-chat.png` | Ask AI chat with sources | Inspiration only | Use the scope chip, grounded answer, on-demand sources, and save-as-note action. |
| `docs/design/concepts/stitch/flow/*.html` | Full Stitch flow: home, selection, transform, editor, Ask AI | Inspiration only | Reference for navigation order and state transitions. Not an implementation spec. |

The original Stitch files live outside the repository at `D:\Documents_main\Academico\Cursos\AntonioLeiva\AI_Expert\Thoughts_V2\design-stitch\stitch_ai_note_assistant_app`. The copies in this repository are the durable reference.

## Generated Concept Images

None. The project uses the existing Stitch concepts as inspiration; `imagegen` was not used.

## Product Feel

- **Calm and private:** generous spacing, soft tonal surfaces, no urgency banners. The app should feel safe for personal thoughts.
- **Local-first:** an unobtrusive "On-device" or "Offline" indicator near AI actions. No cloud icons, account avatars, or sync badges.
- **Editorial:** titles and note excerpts carry the hierarchy. Body text is optimized for sustained reading.
- **Precise AI:** AI is a deliberate action with a visible start, progress, cancel, and result review. It never runs silently or edits content on its own.
- **Trustworthy:** AI output is a draft; sources are available on demand; the app refuses to answer when the notes do not contain enough information.

## Colors

### Light Theme

- **Primary (`#006948`)**: product actions, selected navigation, FAB, active filter chips, save actions.
- **Primary Container (`#00855D`)**: filled selected states and high-emphasis surfaces where white text is needed.
- **Tertiary (`#006194`)**: AI-specific actions, the AI badge, sparkle affordances, and the model/AI readiness accent.
- **Background / Surface (`#FAF8FF`)**: base canvas.
- **Surface Container (`#EAEDFF`)**: note cards, input containers, and grouped content.
- **Surface Container High (`#E2E7FF`)**: chips, badges, and scrolled app bar surfaces.
- **On Surface (`#131B2E`)**: primary text.
- **On Surface Variant (`#3D4A42`)**: secondary text, timestamps, metadata.
- **Outline (`#6D7A72`)**: borders and separators when tonal separation is insufficient.
- **Error (`#BA1A1A`)**: failures, destructive actions, model corruption.

### Dark Theme

- **Background / Surface (`#0F172A`)**: base canvas.
- **Surface Container (`#1E293B`)**: note cards and grouped content.
- **Surface Container High (`#334155`)**: chips, badges, and elevated surfaces.
- **On Surface (`#E2E8F0`)**: primary text.
- **On Surface Variant (`#A9B7CB`)**: secondary text.
- **Primary (`#68DBA9`)**: product actions and selection.
- **Tertiary (`#93CCFF`)**: AI actions and badges.
- **Outline (`#8899A6`)**: borders and separators.

### Color Rules

- Emerald means "product action". Sky-cyan means "AI is involved". Never use the AI color for ordinary links, tags, or navigation.
- Do not rely on color alone to communicate AI readiness, index state, or errors. Pair color with text and an icon.
- Use tonal surfaces first and borders second. Avoid heavy shadows and hard dividers.

## Typography

- Use **Roboto Flex** with a system Roboto fallback. Material 3 type roles map directly to Compose `Typography`.
- Titles and note headers use weight 500-600. Body text uses 400 with 150% line height.
- Keep line length comfortable on phones: note body text should not exceed the screen width minus 32 dp margins.
- Support font scaling up to 1.3x without clipping. Avoid fixed-height text containers.
- Use tabular figures for timestamps and counts when available.

## Layout

- **Phone portrait (MVP):** single column, 16 dp side margins, 16 dp gutters, 4 dp spacing grid.
- **Lists:** note cards stack vertically with 12 dp gaps. Do not use a dense two-column masonry on phones; scanning and selection matter more than density.
- **Detail screens:** full-screen editor with a pinned top app bar and a bottom action area that stays above the keyboard and system navigation bar.
- **Sheets:** AI actions and model setup use bottom sheets with a 32 dp top radius and a drag handle.
- **Touch targets:** minimum 48 dp for every interactive element, including icon buttons and tag chips. Tag chips are visually 32 dp tall but have a 48 dp touch target.
- **Bottom navigation:** three destinations only: Notes, Transform, Ask AI. On the editor screen, the bottom bar is replaced by the editor action bar.

## Shapes

- Note cards: 24 dp radius, soft tonal fill.
- Buttons and chips: fully rounded pills.
- Bottom sheets and modal surfaces: 32 dp top radius.
- FAB: 56 dp square with a 20 dp radius, or an extended pill when a label is needed.
- Avoid mixing sharp and heavily rounded elements in the same hierarchy.

## Components

### Note Card
- Surface container fill, 24 dp radius, 16 dp padding.
- Title in `title-lg`, two-line excerpt in `body-md`, tag chips in a horizontal row, and a relative timestamp.
- Optional AI badge for generated notes. The badge reads "AI" with a sparkle icon and uses the tertiary accent.
- Selected state: primary-container border or fill, plus a check indicator. Do not rely on color alone.

### Top App Bar and Search
- Home uses a large title ("Notes") that collapses into a compact app bar on scroll.
- Search is a filled pill field with a leading search icon. Tag filters sit below it as horizontally scrollable pills.
- The app bar never shows account, cloud, or sync controls.

### Primary Button
- Emerald fill, white text, 48 dp height, full pill radius.
- Used for Save, Create, Download model, and other product actions.

### AI Action Button
- Tertiary fill or tertiary tonal container, 48 dp height, full pill radius.
- Always paired with a sparkle icon or the "AI" label. Never used for non-AI actions.
- Disabled state includes a short reason and a path to AI setup.

### AI Badge
- Small pill with a sparkle icon and "AI" or "On-device".
- Used on generated notes and near AI actions. It is informational, not decorative.

### Tag Chip
- 32 dp visual height, full pill, surface-container-high fill.
- Selected filter: primary-container fill with on-primary-container text.
- Long tag names truncate with an ellipsis; the full name is available on long press or accessibility label.

### Transform Selection
- Multi-select list of notes with checkboxes or selection indicators.
- Sticky bottom bar shows the selected count and the action to summarize the selection. Transform remains the navigation destination.
- Summarize is the only MVP action. Remove Key insights, Action items, Timeline, and Generate note controls; do not show disabled chips or unavailable destinations for deferred actions.
- "Select all" and "Deselect all" are explicit text actions.

### Transform Prompt and Result
- Selected context chips show source note titles and a count.
- No free-form generation instruction or preset switcher is needed for the summarize-only MVP.
- Multi-note results always show a separate section per source, including related notes. Unrelated notes remain valid input; the UI must not require a common topic or suggest an invented relationship.
- Result preview is editable Markdown with a "Save as note" primary action and a "Discard" secondary action.
- Each new execution, including Retry, uses the current UI language. Existing drafts and in-flight generations keep their original language.
- A small footer says "Processed on device" with a shield or chip icon. Do not claim "secure" beyond what the app can guarantee.

### Editor
- Title field at the top, body below. The title is a single line; the body is a multiline Markdown field.
- Formatting toolbar: bold, italic, bulleted list, checklist, link, and preview toggle.
- AI toolbar: Summarize, Transform, Ask AI. Keep it visually separate from formatting actions. Any Transform entry point follows the same summarize-only scope; it must not expose deferred presets.
- Status row: word count, last saved time, and index state ("Indexed" / "Indexing" / "Pending").
- Generated notes show a persistent AI badge and a source count that opens provenance details.

### Ask AI
- Header: "Ask AI", scope chip "All notes", and a clear conversation action.
- Empty state with 2-3 suggested questions derived from note titles or tags.
- Message bubbles: user questions on the right with a primary-container tint; AI answers on the left with a surface-container tint.
- Streaming answer with a stop button and a subtle progress indicator. Do not use a blocking modal.
- Sources disclosure below the answer: "Sources (n)" expands to note title chips with excerpts.
- Keep the previously defined question/answer flow, streaming, Stop, clear-session, sources, Copy, and save-as-note behavior. Starting a new question replaces the prior exchange; this revision adds no follow-up control or conversational memory. Ask sessions are not persisted.
- A footer or badge says "On-device / Offline".

### Model Setup / AI Readiness
- A dedicated setup screen reachable from Settings and from disabled AI actions.
- The readiness card is capability-aware: it names the product state (AI is off / partly ready / ready) and lists Transform and Ask AI with "Ready" or the ordered blockers. Color is never the only signal.
- Shows both model packs (language and embedding), versions, sizes, the total remaining download size, the storage hint, the license, and the storage requirement.
- Primary action: "Download models" (disabled until the Gemma Terms are accepted). Secondary: "Not now" (continue in Notes-Only Mode). "Cancel download" replaces the primary action while a session is active.
- Progress states: not downloaded, waiting, downloading with percentage and bytes, retrying, verifying, installed, failed, needs re-download. A transient "Starting the on-device engine…" state is visible on the gate and on the Transform action until the handshake reaches `Warm`.
- The license section shows the verbatim Gemma notice sentence and a "Gemma Terms of Use" link; the acceptance checkbox persists only when the download starts, and an accepted row replaces it afterwards.
- Wi-Fi recommendation and storage preflight are explained before the download starts.
- After setup, a small readiness card shows the product state and both capability rows; Settings also offers "Open AI setup".

### Settings
- Sections: AI Readiness, Models, Index, Data, Appearance, About/Licenses.
- AI Readiness: state, model versions, index state, last indexed time, reindex action.
- Data: export, import, storage usage.
- Appearance: theme (system/light/dark), dynamic color (off by default in the MVP).
- About: the installed app version, a brief local privacy statement, and model license notices are shown directly in Settings in English and Spanish.

### Empty and Error States
- No notes: friendly prompt to create the first note, with a FAB and a short example.
- No search results: show the query, clear filters, and suggest creating a note.
- AI not ready: explain what is missing and offer setup; never show a dead AI button without context.
- No relevant sources: an honest "Your notes do not contain enough information" answer with a suggestion to add notes or rephrase.
- Model download failure: show the error, required space, retry, and the option to continue notes-only.
- Index failure: show the affected note count and a retry/reindex action.

## Core Screens

1. **Home / All Notes** - title, search, tag filters, note list, FAB.
2. **Note Editor** - title, Markdown body, formatting toolbar, AI toolbar, save/index status.
3. **Transform Selection** - multi-select notes, selected count, Summarize action.
4. **Transform Prompt and Result** - selected sources, streamed per-source summary, editable preview, save/discard.
5. **Ask AI** - library scope, conversation, streamed grounded answer, sources on demand, save as note.
6. **Model Setup / AI Readiness** - pack download, verification, readiness, reindex.
7. **Settings** - AI state, data export/import, appearance, licenses.

The navigation keeps Notes, Transform, and Ask AI with nested editor, result, settings, and setup screens. Stitch concepts remain visual inspiration; their additional action controls are not MVP requirements. The summarize-only picker implements the reduced controls agreed in the 2026-11-12 discovery while retaining stable historical route identifiers. Existing design tokens, assets, and accessibility requirements remain authoritative.

## Responsive Baseline

- **Phone portrait:** primary target. 16 dp margins, full-width cards, bottom navigation, editor action bar above the keyboard.
- **Phone landscape:** keep the same structure; ensure the editor and AI sheets remain usable with a reduced height. Do not introduce a two-pane layout in the MVP.
- **Tablet / foldable (later):** use a navigation rail and a list-detail layout. The design tokens and components should already support this without a redesign.
- **Minimum width:** verify at 320 dp. **Large font:** verify at 1.3x and 2x accessibility font scale for critical flows.
- **Insets:** handle status bar, navigation bar, and IME insets with Compose inset APIs. The bottom action bar must remain visible above the keyboard.

## Accessibility Baseline

- Body text contrast at least 4.5:1; large text and icons at least 3:1.
- Every icon button has a content description. Decorative icons are marked as such.
- Touch targets are at least 48 dp, even when the visual element is smaller.
- AI streaming uses a polite progress indicator; do not announce every token. Announce completion and errors.
- Provide a visible "Stop" action during generation and a way to recover from errors.
- Do not use color alone for selection, AI state, index state, or errors. Use text, icons, and shape.
- Support TalkBack order that follows the visual hierarchy. Test the editor, selection, and Ask AI flows with TalkBack.
- Respect reduced motion. Prefer fades and subtle size changes over large movements.
- Support dynamic font scaling and text truncation without losing access to full content.

## Do's and Don'ts

### Do
- Do show "On-device" or "Offline" near AI actions.
- Do keep notes fully usable when models are missing or the index is rebuilding.
- Do treat every AI result as an editable draft.
- Do keep sources hidden by default but always available on demand.
- Do make cancellation, progress, and errors visible.
- Do use the tertiary accent consistently for AI and the primary emerald for product actions.
- Do preserve the calm, editorial reading rhythm on phone screens.

### Don't
- Don't imply cloud AI, accounts, sync, or remote storage.
- Don't use "Gemini", "cloud", or fictional latency/sync claims from the Stitch mockups.
- Don't auto-save AI output into the Library.
- Don't hide sources permanently or make them impossible to inspect.
- Don't use the AI accent for ordinary navigation or tags.
- Don't show fake metrics, note counts, or "AI indexed" claims that the app cannot verify.
- Don't block the whole app while a model downloads or the index rebuilds.
- Don't add voice, images, or rich-text editing controls to the MVP UI.

## Open Design Questions

- Should dark theme ship in the MVP or follow immediately after? Recommendation: ship system dark theme in the MVP because the palette is already defined.
- Should Material You dynamic color be available? Recommendation: off by default to preserve the emerald/AI-cyan semantics; offer it as an experiment later.
- How much onboarding is needed before the first note? Recommendation: one short screen explaining local notes and optional AI setup, skippable.
- Should the AI badge remain on a generated note after the user edits it substantially? Recommendation: yes, with provenance visible; origin does not change.
- How prominent should the model download be on first launch? Recommendation: a dismissible card on Home plus a Settings entry; never a blocking gate.
- Should Transform and Ask AI be separate bottom-navigation destinations or entry points from Home? Recommendation: keep three destinations (Notes, Transform, Ask AI) for fast access, matching the Stitch flow.

## Accessibility corrections (2026-11-20)

Dark on-surface-variant is #A9B7CB so secondary text on surface-container-high (#334155), including tag labels, has5.09:1 contrast (formerly4.04:1). The light selected pair already meets4.5:1 and stays unchanged. Populated editor fields keep semantic labels; tag entry uses a persistent Material label. Editor content scrolls above the fixed status/formatting dock when the keyboard reduces height. Formatting controls have explicit48dp bounds and horizontal scrolling; Ask places the question field above its action to retain input width at large text sizes.

## Language setting and AI guidance (implemented 2026-11-29)

Settings shows a two-option English/Español control in a Language section placed before Appearance. The choice is persisted locally, independent of the Android locale, with English on first launch; option labels stay as endonyms ("English", "Español") while the section title and body are translated. Selecting a language re-renders the whole UI immediately, including bottom-bar labels, Settings, Ask, Transform, editor labels and formatted dates, without restarting or modifying stored notes. Rows are full-width `selectable` targets with a radio indicator, a48dp minimum height and explicit semantics; no status relies on color alone.

Ask shows one persistent, non-dismissible guidance line in its scroll column, visible in both the empty and answered states. Transform shows the equivalent line directly below the Summarize header. Both state that notes/questions in the app language work best and that other-language input may reduce accuracy, while every note stays eligible: no modal warning, language detection, note filtering, per-note dialog or dismiss checkbox. Text uses `bodyMedium`/`bodySmall` on `onSurfaceVariant` and remains readable and reachable at320dp and2x font scale.
