# Feature Implementation Spec: Limit Transform to Summarize

## Source Feature

- `id`: `summarize-only-transform`
- `area`: `ai-actions`
- `depends_on`: `transform-note-selection`, `summarize-selection` (both accepted)
- `status`: `not_started` at planning
- Source: `feature_list.json`; base `0cf3f87`, agreed discovery dated 2026-11-12.

## Goal

Transform exposes Summarize as its only action. Remove Key insights, Action items,
Timeline, and Generate note controls while retaining note selection, readiness gates,
streaming, editable preview, save, discard, and back navigation. The normal device
suite must exercise the actual summarize route through deterministic fakes.

## Non-Goals

- Per-source summary formatting and per-execution language changes belong to later features.
- Do not change model/runtime, prompt budgets, schema, provenance persistence, Ask AI, or recovery.
- Do not implement deferred presets or free-form generation, delete historical enum ids,
  or remove defensive handling of existing typed routes merely because controls disappear.
- No real-model/download test is required for this UI restriction; no new testing framework.

## Job Story

When selecting notes for an AI action, I want a working Summarize action without
unavailable alternatives, so I can review and optionally save a useful draft.

## Users And Permissions

One local device owner; existing setup/license and capability readiness rules remain.
No account, network, storage permission, or access-model changes.

## Acceptance Scenarios

### 1. Only Summarize is available

Given populated, empty, or loading Transform, when the screen renders, then no
interactive Key insights, Action items, Timeline, or Generate note control appears.
The action clearly communicates summarization in English and Spanish; Transform
remains the navigation destination. Do not retain a meaningless preset chooser.

### 2. Selection and handoff remain correct

Given active notes, when toggling/selecting all/deselecting or deleting a selected note,
then count and enabled state stay correct. With no selection or an unready capability,
the action is disabled. A valid handoff always uses `summarize`, in rendered note order.
Back, tab switches, and activity recreation retain the accepted selection behavior.

### 3. Existing summary flow remains usable

Given ready AI and selected notes, when opening Summarize through a fake-backed test,
then streamed/completed draft states render. Editing and saving create the existing
Generated Note/provenance; discard/back do not save it. Stop still cancels work.
The unchanged production generator remains the default in the real app.

### 4. Tests cannot start real generation accidentally

Given default navigation/selection tests, when the only available action opens its
prompt, then a deterministic generator handles it without downloading/loading any
model or depending on installed model bytes. Activity recreation keeps that isolation.
Opt-in `RealSummaryDeviceTest` remains a separate production-path test and unchanged.

## Relevant Skills

- `.agents/skills/testing-setup/SKILL.md`: use existing Compose/JUnit infrastructure,
  deterministic domain fakes, behavior coverage, and existing screenshot test suite.
  Its broad infrastructure/reporting/matrix suggestions do not expand this focused
  feature or override the repo's device tests and 320 dp/font-scale baseline.
- `.agents/skills/feature-spec/SKILL.md`: planning contract only; role skills govern
  subsequent implementation and independent validation.

## Repository Research

### Files Inspected

- `ui/transform/TransformScreen.kt`: fixed preset header, selection controls, sticky dock.
- `ui/transform/TransformPresetRow.kt`: preset chooser control to remove from reachable UI.
- `ui/transform/TransformRoute.kt`: selection/readiness ownership and preset callback wiring.
- `feature/transform/TransformSelectionViewModel.kt`: mutable preset choice and handoff.
- `Navigation.kt`: obtains production generator via AiEntryPoint for prompt ViewModel factory.
- `MainActivity.kt`: production `ThoughtsApp()` root, no test generator override today.
- `ai/di/InferenceModule.kt`: production singleton generator/engine bindings.
- `androidTest/.../navigation/AppNavigationTest.kt` and `transform/TransformSelectionTest.kt`:
  launch MainActivity and deliberately pick Key insights to avoid inference.
- `screenshotTest/.../ui/TransformSelectionScreenshotTest.kt`: Key insights/Timeline
  selection fixtures plus existing summary states and unsupported-preset defensive preview.
- `app/build.gradle.kts`: AndroidJUnitRunner, Compose device tests and AGP screenshot suite.
- `ARCHITECTURE.md`: documents five presets and the old unsupported-preset test workaround.
- Testing-setup skill and its bundled Hilt testing guidance: existing domain interface
  enables fakes without converting the full test application to Hilt testing.

Paths above are under `app/src/main/kotlin/com/thoughts/app/` unless source-set qualified.

### Existing Patterns And Gaps

Keep stateless screen/stateful route separation, entry-scoped ViewModels, readiness
gate and inset ownership. Existing repositories and GeneratedNoteRepository save
contracts remain. The old non-Summarize navigation test workaround cannot survive
control removal; inject a fake before the prompt is created rather than relying on
missing model files to fail safely.

## Technical Approach

1. Remove the chooser and its selection callback from reachable screen/route APIs;
   simplify the picker state/VM to a fixed Summarize handoff. Preserve stable preset
   identifiers in domain/typed routes and defensive prompt handling as appropriate.
2. Replace picker/dock copy with clear EN/ES summarize wording. Keep counts, 48 dp
   targets, readiness/warming copy, select-all actions, and existing test-tag semantics.
3. Prefer a narrow, explicit optional `SelectionSummaryGenerator` override to the app
   composition root, defaulting to the existing AiEntryPoint production generator.
   Supply it from a debug-only ComponentActivity rendering ThoughtsTheme and
   ThoughtsApp. Declare this activity non-exported in the debug manifest; its onCreate
   must always supply the fake, including on recreation. Do not add a production
   mutable global, intent extra, or runtime switch enabling test behavior. An equivalent
   existing DI/factory override is acceptable if it preserves recreation isolation and
   introduces no new testing dependencies; document the chosen seam in implementation notes.
4. Share deterministic fake fixtures between navigation and Transform device tests.
   Cover handoff/back and a completed draft edit/save/discard/stop path using the real
   ViewModel/repositories where practical. Existing prompt JVM tests remain relevant.
5. Update selection screenshots to summarize-only states and regenerate affected
   references. A defensive unsupported-route preview may remain if unreachable from
   normal controls; it must not be presented as an available MVP action.

## Expected File Changes

- Modify picker screen/route/state/VM; remove unused chooser file if no references remain.
- Modify `Navigation.kt` only for the explicit domain-port test seam.
- Modify EN/ES strings and all affected preview call sites, including shell/setup previews.
- Modify selection JVM tests and navigation/Transform device tests.
- Add the non-exported debug-only fake host/activity and debug manifest declaration,
  plus shared androidTest Compose/repository helpers.
- Modify screenshot source/reference PNGs under the existing screenshot directories;
  delete obsolete renamed selection-reference images rather than leaving stale baselines.
- Update this spec's implementation notes/tasks and selected feature/progress evidence.

## Visual Design Impact

- Follow `DESIGN.md`: same tokens/layout, reduced chooser, explicit Summarize action.
- States: populated, selected, empty, dark, 320 dp/large font, readiness/warming.
- No generated design assets or redesign; summary result behavior remains intact.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update as-built picker and test-isolation description.
- `docs/domain-model.md`, `docs/technical-discovery.md`, and risks: remove stale claims
  that the accepted picker still offers deferred controls or tests rely on Key insights;
  preserve unresolved source-section/language work and historical accepted evidence.
- `DESIGN.md`: update only baseline wording now contradicted by this implementation.
- `AGENTS.md`: no change needed; revised scope and verification rules already exist.
- `CONSTRAINTS.md`: no new file/rule expected; record only a newly discovered durable constraint.

## Implementation Tasks

- [x] Run startup baseline, mark only this feature in progress, preserve accepted records.
- [x] Restrict picker UI/state/handoff and localize summarize-only copy.
- [x] Introduce explicit root test seam and recreation-safe fake activity/fixtures.
- [x] Update meaningful JVM/device regression coverage and affected previews/references.
- [x] Run required verification; update as-built docs and raw evidence; leave `passing`.

## Verification Plan

- Startup only: `timeout 600 ./init.sh`; no long-running process; fix baseline failures first.
- Post-change: `timeout 600 bash scripts/gw.sh :app:testDebugUnitTest`.
- Regenerate then compare: `:app:updateDebugScreenshotTestDefaultTestSuite` followed by
  `:app:testDebugScreenshotTestDefaultTestSuite`, each through `timeout 600 bash scripts/gw.sh`.
- `timeout 600 bash scripts/gw.sh :app:connectedDebugAndroidTest` on a discovered available
  device, serialized, with `ANDROID_SERIAL` explicitly selected when appropriate.
  This is the existing persistent UI/E2E surface; no separate framework is needed.
- `timeout 600 bash scripts/gw.sh :app:lintDebug`; document existing warnings separately.
- Redirect each Gradle invocation to a log, inspect its tail/raw reports, and do not
  duplicate assembleDebug after tasks already compile the affected variant.
- `git diff --check`; verify unchanged ObjectBox schema, production model path, and
  no runtime dependency/permission/backup changes. A non-exported debug-only host manifest declaration is allowed; release stays unchanged.

## Evidence To Capture

Record base SHA plus exact working-tree state, command logs, XML counts, screenshot
comparison/reference paths, device/API identity, and isolation strategy in feature/progress.
Default tests load/download no real model; explicitly show fake-backed handoff behavior.
Inspect resulting screenshots for control absence, readable counts/action, narrow layout.

## Validator Checklist

- [x] Deferred controls absent; reachable picker handoff is Summarize only.
- [x] Selection/readiness/back/recreation and accepted draft save/discard/stop work.
- [x] Default navigation/selection suite is deterministic and model-free after recreation.
- [x] Production default remains the real generator; no accessible test bypass or schema change.
- [x] Required raw evidence matches current source/test state; screenshots are current.
- [x] Docs describe the new as-built picker without claiming later features complete.
- [x] Only selected feature advances to passing; independent validator supplies final verdict.

## Implementation Notes

Implemented and self-verified on the uncommitted working tree from `0cf3f87`.
The picker fixes Summarize while retaining stable historical preset/route ids and
defensive unsupported-route handling. No source-section or language behavior changed.

The initial androidTest-only host failed 18 connected launches because
Instrumentation.startActivitySync cannot launch the test APK in another process.
The host/fake therefore lives solely in `src/debug`, with a non-exported debug
manifest entry and the standard target Hilt application. The existing v2 Compose
rule launches it normally and reapplies the fake on recreation. No mutable global,
intent override, test framework, or runtime dependency was added; normal
`ThoughtsApp()` keeps the real generator. Merged release manifest excludes the host.

Raw evidence is recorded in `feature_list.json` and Session 035 of `PROGRESS.md`:
startup passed; unit39suites/268tests/0failures/1skip; screenshots38/38 with
diffPercent0.0; focused connected18/18; full connected36tests/0failures/1intentional
real-model skip; lint0errors/4existingwarnings; debug/release manifest guards passed.
Selected and narrow/large-font screenshots were inspected. The obsolete renamed
KeyInsights reference was removed.

Final app/src tree SHA256: `9d52b517a3148ddc10e7c8d5938eecca1db11eec26962babb578e227bfe099fe`.
Feature state is `passing`, ready for independent validation; no acceptance or commit
is claimed by the implementer.

Independent validation (2026-11-12): ACCEPT, 7/7 checklist items pass; see docs/validations/summarize-only-transform.md. The recorded fingerprint uses PowerShell Sort-Object on absolute rg paths before separator normalization and path-prefix removal; the validator reproduced it exactly. Main orchestrator persisted accepted after this verdict.
