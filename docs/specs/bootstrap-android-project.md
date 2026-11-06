# Feature Implementation Spec: Bootstrap the Android project

## Source Feature

- `id`: `bootstrap-android-project`
- `area`: `bootstrap`
- `depends_on`: none
- `status`: `accepted`
- `source`: `feature_list.json`

## Relevant Skills

Loaded per `AGENTS.md`:

- `.agents/skills/android-cli/SKILL.md` - required. Used for template-based project creation (`android create empty-activity`, which is tagged `agp-9`), SDK/emulator management, `android build`/`run`, and `android studio version-lookup` for pinned versions.

Reference only, not executed in this slice:

- `.agents/skills/litert-lm/SKILL.md` and `.agents/skills/litert-runtime/SKILL.md` - consulted only to confirm the LiteRT-LM artifact/version. No engine code is written in this feature.
- `.agents/skills/testing-setup/SKILL.md` - deferred. This slice ships only the template's default JVM/UI test scaffolding; full testing strategy belongs to the features that add real behavior.

## Goal

Turn the docs-only harness into a buildable Android application. After this feature, `./gradlew assembleDebug` produces a debug APK, the APK launches a Compose screen branded as Thoughts, and every runtime dependency the later features depend on (Kotlin, Compose, Material 3, Hilt, ObjectBox, LiteRT-LM, MediaPipe Tasks, Navigation Compose, WorkManager, DataStore, kotlinx-serialization) is declared, pinned, and resolvable at compile time.

This is the foundation slice: it proves the toolchain, the module shape, and the dependency set compile on this machine with `minSdk 29`. It does not add product behavior.

## Non-Goals

- No domain entities, ObjectBox store creation, or schema (`objectbox-domain-storage`).
- No navigation destinations beyond the single placeholder screen (`app-navigation-shell`).
- No model download, no `INTERNET` permission, no LiteRT-LM engine or MediaPipe embedder instantiation (`model-pack-download`, `ai-readiness-states`).
- No navigation graph, ViewModels, repositories, DI modules, or use cases beyond what the compile check needs.
- No baseline profiles, screenshot tests, or Macrobenchmark harness.
- No release signing configuration, CI, or Play configuration.

## Job Story

When I clone this repo and run the standard startup path,
I want a compiling Android app with the full dependency set already wired,
so I can implement the domain and UI features without re-litigating the build setup.

## Users And Permissions

- Developer/agent: can build and run the debug variant locally.
- App user: sees a static placeholder screen; no data is read or written.
- Permissions: the app grants itself no capability. The merged APK inherits four WorkManager permissions (`WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`) plus the auto-generated `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; `ACCESS_NETWORK_STATE` grants no network access.
- `android.permission.INTERNET` is intentionally absent. The MediaPipe dependency chain pulls `com.google.android.datatransport:transport-backend-cct` (with `firebase-encoders`), which requests it; the manifest strips it with `tools:node="remove"` so the app cannot open sockets. `model-pack-download` is the only feature allowed to remove that line.
- Data leaving the device: none. `android:allowBackup="false"` plus `res/xml/data_extraction_rules.xml`, which excludes every supported backup domain, including device-protected storage (`device_*`), from both cloud backup and device-to-device transfer. Cross-platform transfer is not configured because there is no non-Android counterpart; if one is added, it must exclude the same domains. In-app export/import is the only supported backup path (`export-import-backup`).

## Acceptance Scenarios

### Scenario 1: Debug build from a clean checkout

Given a fresh clone with only the Gradle wrapper present
When I run `./gradlew assembleDebug`
Then the build succeeds and produces `app/build/outputs/apk/debug/app-debug.apk`.

### Scenario 2: App launches with the placeholder screen

Given the debug APK is installed on a running emulator
When the launcher activity starts
Then a Compose screen shows the app name "Thoughts" and a short local-first subtitle, and no crash appears in logcat.

### Scenario 3: Declared dependencies resolve

Given the version catalog and `app/build.gradle.kts`
When I run `./gradlew :app:dependencies --configuration debugCompileClasspath`
Then ObjectBox, Hilt, LiteRT-LM, MediaPipe `tasks-text`, Navigation Compose, WorkManager, DataStore, and Compose artifacts appear in the resolved graph.

### Scenario 4: Standard startup path

Given the repository is bootstrapped
When I run `./init.sh`
Then it detects `./gradlew` and runs the non-blocking baseline (`--version` + `assembleDebug`) and exits successfully without starting a long-running process.

### Scenario 5: minSdk enforcement

Given `minSdk 29` is configured
When I inspect the merged debug manifest
Then the APK declares `minSdkVersion 29`, and no dependency requires a higher minimum.

## Repository Research

### Files Inspected

- `AGENTS.md` - startup workflow, required artifacts, definition of done.
- `PROGRESS.md` - current state is `pre-bootstrap`; next ready feature is this one.
- `feature_list.json` - feature metadata and verification list.
- `init.sh` - already branches on the existence of `./gradlew`; the bootstrap branch is written but never has run.
- `docs/technical-discovery.md` - stack, module shape, runtime rules, testing expectations.
- `docs/risks-and-open-questions.md` - Hilt versus Koin, Navigation Compose versus Navigation 3, Markdown renderer, screenshot tooling.
- `CONTEXT.md` - domain glossary and rejected terms.
- `DESIGN.md` - colors, typography, shapes, spacing used by the placeholder screen and theme.
- `docs/specs/` - did not exist; this file creates it.

Environment facts verified on this machine:

- JDK on `PATH` is OpenJDK `25.0.3`; Android Studio's bundled JBR is also 25.0.3.
- `ANDROID_HOME` = `C:\Users\JP\AppData\Local\Android\Sdk`; installed platforms include `android-36`, `android-37`; `adb` is present.
- `android` CLI is available and `android create` offers exactly one template: `empty-activity` (tags: `compose`, `activity`, `agp-9`).
- Latest stable versions resolved by `android studio version-lookup`: AGP `9.5.1`, Gradle `9.9.0`, Kotlin `2.4.21`, Compose BOM `2026.09.00`, Hilt `2.60.1`, ObjectBox `5.4.2`, LiteRT-LM `0.19.1`, MediaPipe `tasks-text` `1.2.2`, Navigation Compose `2.10.2`, WorkManager `2.12.0`, DataStore `1.3.0`, KSP `2.3.13`, Android SDK `37`, build-tools `37.0.0`.
- No device or emulator is currently connected (`adb devices` is empty), so launch verification requires creating/starting an AVD.

### Existing Patterns To Follow

- Harness-first repo: `feature_list.json` is the source of truth, `PROGRESS.md` carries session evidence, `init.sh` is the standard gate.
- `init.sh` must stay non-blocking and must never start a dev server or emulator.
- Single `app` module with package boundaries (`data`, `domain`, `ai`, `feature.notes`, `feature.ai`, `feature.settings`) per `docs/technical-discovery.md`; do not over-modularize.
- `minSdk 29`; `compileSdk`/`targetSdk` at the latest stable SDK available.
- `applicationId`/namespace decided with the user: `com.thoughts.app`.

### Current Gaps

- No Gradle build, wrapper, module, manifest, source, resources, or theme exists.
- No `local.properties`; the build needs `sdk.dir` or `ANDROID_HOME` (already exported).
- Repository `.gitignore` exists but does not yet cover Gradle/Android build output; it must not be clobbered by the template.
- Root directory is not empty, so `android create` needs `--force`, which would overwrite `AGENTS.md`, `.gitignore`, and docs. Generate in a temp directory and copy in selectively.
- `docs/specs/` did not exist; created by this spec.

## Technical Approach

1. Generate a throwaway project with `android create empty-activity --name="Thoughts" --application-id=com.thoughts.app --namespace=com.thoughts.app --min-sdk=29 --output=<temp dir>`. Use the generated Gradle wrapper, `settings.gradle.kts`, `gradle/libs.versions.toml`, `gradle.properties`, root `build.gradle.kts`, `app/build.gradle.kts`, manifest, theme resources, and source layout as the baseline so AGP/Gradle/Kotlin versions come from the working template rather than being hand-rolled.
2. Copy only generated files into the repo root. Never overwrite `AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `DESIGN.md`, `docs/`, `.agents/`, or the existing `.gitignore`; merge needed ignore entries into the existing file instead.
3. Pin the rest of the stack in `gradle/libs.versions.toml` using the versions above, and add to `app/build.gradle.kts`:
   - Compose BOM `2026.09.00`, Material 3, activity-compose, lifecycle-viewmodel-compose.
   - Hilt `2.60.1` (`hilt-android`, `hilt-compiler`, AndroidX Hilt navigation compose if needed later).
   - ObjectBox `5.4.2` with the `io.objectbox` Gradle plugin and its processor.
   - LiteRT-LM `com.google.ai.edge.litertlm:litertlm-android:0.19.1`.
   - MediaPipe `com.google.mediapipe:tasks-text:1.2.2`.
   - Navigation Compose `2.10.2`, WorkManager `2.12.0`, DataStore Preferences `1.3.0`, kotlinx-serialization.
   - JVM tests (JUnit 4, kotlinx-coroutines-test) and the template's `androidTest` Compose UI test dependencies.
4. Structure source packages under `com.thoughts.app` to match the planned boundaries: `ThoughtsApplication` annotated with `@HiltAndroidApp`, `MainActivity` with `@AndroidEntryPoint` hosting a `ThoughtsTheme` + `PlaceholderScreen` composable. Create empty `data/`, `domain/`, `ai/`, `feature/` package directories with `package-info`-style placeholder files only if they compile cleanly; otherwise defer and record it.
5. Theme from `DESIGN.md`: light/dark color schemes with the documented hex values, `Roboto Flex` typography fallback to the default sans family if the font asset is not bundled, and the documented corner radii. No dynamic color, no custom font download.
6. Keep the placeholder screen string resources in `res/values/strings.xml` plus `res/values-es/strings.xml`, honoring the Spanish/English requirement from day one.
7. Update `init.sh` only if the existing `./gradlew` branch is insufficient; the expected outcome is that its bootstrap branch already works unchanged.
8. Create `ARCHITECTURE.md` describing module shape, package boundaries, dependency direction, and the rule that models live outside the APK.

## Expected File Changes

Paths are provisional where the template decides exact naming; the implementer should reconcile and record the final list in `PROGRESS.md`.

- `gradlew`, `gradlew.bat`, `gradle/wrapper/*` - create; wrapper from the template.
- `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/libs.versions.toml` - create; project and pinned versions.
- `app/build.gradle.kts` - create/modify; module config, `minSdk 29`, Compose, plugins, full dependency set.
- `app/src/main/AndroidManifest.xml` - create; `ThoughtsApplication`, `MainActivity`, no permissions.
- `app/src/main/kotlin/com/thoughts/app/ThoughtsApplication.kt` - create; `@HiltAndroidApp`.
- `app/src/main/kotlin/com/thoughts/app/MainActivity.kt` - create; `@AndroidEntryPoint` + Compose content.
- `app/src/main/kotlin/com/thoughts/app/Navigation.kt`, `NavigationKeys.kt` - create; Navigation 3 shell with one destination.
- `app/src/main/kotlin/com/thoughts/app/ui/theme/{Color,Type,Shape,Theme}.kt` - create; `DESIGN.md` tokens.
- `app/src/main/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreen.kt` - create; static "Thoughts" screen with a Preview.
- `app/src/main/res/xml/data_extraction_rules.xml` - create; excludes every supported backup domain, including `device_*`, from cloud backup and device transfer (the template's `backup_rules.xml` was deleted as unused).
- `app/src/main/res/values/strings.xml`, `app/src/main/res/values-es/strings.xml` - create; app title and subtitle.
- `app/src/main/res/values/themes.xml` (plus `values-night` if the template splits it) - create/modify; splash/window theme.
- `app/src/test/...`, `app/src/androidTest/...` - create; template default test kept compiling.
- `.gitignore` - modify; add Gradle/Android entries without losing existing ones.
- `local.properties` - create locally, git-ignored; never committed.
- `ARCHITECTURE.md` - create; module and package boundaries.
- `PROGRESS.md`, `feature_list.json` - modify; status and evidence.

## Visual Design Impact

- UI involved: yes (single static screen).
- Design source: `DESIGN.md`.
- Screens or states affected: app shell placeholder only - app bar title "Thoughts" and a short local-first subtitle; no data states, no empty state, no AI states.
- New design artifact required: no - the tokens already exist in `DESIGN.md`; this slice only proves the theme plumbing.

## Durable Documentation Impact

- `ARCHITECTURE.md`: create - this feature establishes the module shape, package boundaries, and dependency direction for every later feature.
- `CONSTRAINTS.md`: not needed - durable MUST rules for this slice are already captured in `AGENTS.md` and `docs/technical-discovery.md`; do not duplicate them.
- `AGENTS.md`: update - the "Current Stack" and startup/verification expectations change from `pre-bootstrap` to a concrete Gradle command set.
- Other docs: `PROGRESS.md` (current verified state, standard verification path, session log) and `docs/technical-discovery.md` only if a pinned version contradicts an earlier assumption.

## Implementation Plan

1. Load `android-cli`, then generate the template project into a temp directory with the agreed id, namespace, and `minSdk`.
2. Import the generated files into the repo without touching existing harness/docs files; add `sdk.dir` to a local, ignored `local.properties`.
3. Extend `gradle/libs.versions.toml` and `app/build.gradle.kts` with the pinned dependency set and the ObjectBox/Hilt/KSP wiring; sync until `assembleDebug` is green.
4. Write the application class, activity, theme from `DESIGN.md`, placeholder screen, and localized strings.
5. Create/start an AVD, install and launch the APK, capture the running screen, and check logcat for crashes.
6. Update `ARCHITECTURE.md`, `AGENTS.md`, `PROGRESS.md`, and `feature_list.json` with evidence.

## Implementation Tasks

- [x] Generate the `empty-activity` template into a temp directory and diff it against the repo.
- [x] Copy the wrapper, Gradle scripts, catalog, and `app` module into the repo, preserving all harness files and the current `.gitignore`.
- [x] Add the pinned dependency set plus Hilt, ObjectBox plugin/processor, LiteRT-LM, and MediaPipe to the catalog and `app/build.gradle.kts`.
- [x] Implement `ThoughtsApplication`, `MainActivity`, the `DESIGN.md`-based theme, and the placeholder screen with a `@Preview`.
- [x] Add `strings.xml` (English) and `values-es/strings.xml` (Spanish).
- [x] Run `./gradlew assembleDebug` and `./gradlew testDebugUnitTest` until green.
- [x] Create/start an AVD, install the debug APK, launch it, verify no crash, and capture a screenshot.
- [x] Run `./init.sh` and confirm the Gradle baseline branch passes.
- [x] Update `ARCHITECTURE.md`, `AGENTS.md`, `PROGRESS.md`, and `feature_list.json`.

## Verification Plan

- `./gradlew assembleDebug` exits `0` and writes `app/build/outputs/apk/debug/app-debug.apk`.
- `./gradlew testDebugUnitTest` exits `0` (template test plus any smoke test added).
- `./gradlew :app:dependencies --configuration debugCompileClasspath` lists ObjectBox, Hilt, LiteRT-LM, MediaPipe `tasks-text`, Navigation 3, WorkManager, DataStore, and Compose.
- `$ANDROID_HOME/build-tools/<version>/aapt2 dump badging app/build/outputs/apk/debug/app-debug.apk` (or `apkanalyzer`/`aapt dump badging`) reports `sdkVersion:'29'` and `package: name='com.thoughts.app'`.
- No emulator is currently attached: create one with `android emulator create` (or use an existing AVD), start it with `android emulator start`, then `android install` + `android run` (or `./gradlew installDebug` + `adb shell am start`). Confirm the placeholder screen and check `adb logcat` for exceptions.
- `./init.sh` runs the non-blocking Gradle baseline and exits `0`. It must not start an emulator or any long-running process.
- No persistent E2E command exists yet, and this feature adds no user/API flow beyond launching a static screen, so launch coverage is the placeholder Compose instrumentation test plus manual/ADB-driven verification, which must be recorded as evidence.

## Evidence To Capture

- `assembleDebug` and `testDebugUnitTest` command output (success lines) in `PROGRESS.md`.
- `:app:dependencies` confirmation that each required artifact resolves, in `PROGRESS.md`.
- `aapt badging` output showing `minSdkVersion 29` and `applicationId com.thoughts.app`.
- Emulator screenshots at `docs/artifacts/bootstrap-android-project/placeholder-en.png` (light) and `placeholder-dark.png` (dark), referenced from `PROGRESS.md`.
- `./init.sh` exit status.
- Update `feature_list.json`: `status` -> `in_progress` while working, then `passing`/`accepted` with the evidence entries above.

## Validator Checklist

- [x] Implementation stays within this feature's scope (no entities, no navigation graph, no AI runtime code).
- [x] All five acceptance scenarios pass.
- [x] Evidence for the build, dependency resolution, `minSdk`, launch, and `init.sh` is recorded.
- [x] Harness files (`AGENTS.md`, `PROGRESS.md`, `feature_list.json`, `CONTEXT.md`, `DESIGN.md`, `.agents/`) were not clobbered by the template import.
- [x] `PROGRESS.md` and `feature_list.json` are updated, and `./init.sh` still runs green from a clean state.
- [x] No unrelated product behavior, permissions, or extra feature work was added.

## Implementation Notes (as built)

Deviations from the plan above, all deliberate:

- The `android create` template only accepts `--name`, `--minSdk` and `-o`, so the generated project used `com.example.thoughts`; the module was renamed to `com.thoughts.app` after the import.
- Toolchain moved to AGP `9.5.1` and Gradle `9.9.0`: the template's AGP `9.0.1` failed to apply under JDK 25. Kotlin stays at the template's `2.3.20` (built-in Kotlin); Compose BOM raised to `2026.09.00`.
- Navigation 3 (`1.0.1`) is kept instead of Navigation Compose: it is the template default and already wired. `docs/technical-discovery.md` was updated to match.
- `org.gradle.configuration-cache=false`: the ObjectBox 5.x plugin's `objectboxPrepareBuild` task captures a `Project` reference and cannot be serialized.
- ObjectBox code generation uses `com.android.legacy-kapt` because `org.jetbrains.kotlin.kapt` is incompatible with AGP 9 built-in Kotlin. ObjectBox 6.0.0-beta3 + KSP is the documented future alternative.
- `init.sh` clears the deprecated `ANDROID_PREFS_ROOT` variable; AGP 9 fails configuration when it conflicts with `ANDROID_USER_HOME`. It also falls back to `bash ./gradlew` when the wrapper loses its executable bit on Windows.
- `docs/specs/` is created by this feature and is now part of the durable documentation surface.
- Launch verification used the pre-existing `Thoughts_Test` AVD. The device also carries a stale `com.example.thoughts` package from earlier experiments; it is unrelated to this repository.
- Sources live under `app/src/main/kotlin` (the `android create` template layout), not `app/src/main/java` as first drafted above.
- Backup is disabled: `android:allowBackup="false"` plus `dataExtractionRules` excluding every supported domain, including `device_*`, because Android Backup would otherwise ship note data off the device and contradict the local-only promise. Cross-platform transfer stays unconfigured while there is no non-Android counterpart. The template's unused `res/xml/backup_rules.xml` was deleted.
- `android:windowSoftInputMode="adjustResize"` lives on `MainActivity`, not on `<application>`; the latter is not a valid application attribute and was silently ignored.
- `PlaceholderScreenTest` resolves its expected copy from string resources, so it also passes on a Spanish-locale device.
- The launch window follows the Compose light/dark palette through `values/colors.xml` and `values-night/{colors,themes}.xml`.
- The unused `androidx.hilt:hilt-navigation-compose` dependency was removed; Navigation 3 does not use it.
- `androidxLifecycleViewmodelNav3` is pinned to `2.11.0` to match what the dependency graph actually resolves.

### Validator Follow-Up (applied)

Independent validation returned `revise` with two blocking findings: the `allowBackup="true"` privacy contradiction and the inaccurate permission statement. Both were fixed as described above, and the permission inventory now reflects the merged manifest including WorkManager's inherited permissions.

### Second Validator Pass (applied)

The independent revalidation returned `accept` with non-blocking follow-ups. They were applied: the backup rules now exclude device-protected storage (`device_*`), `android:windowSoftInputMode` moved from `<application>` to `MainActivity`, `PlaceholderScreenTest` resolves its copy from string resources, the launch window follows the Compose dark palette through `values-night`, the unused `androidx.hilt:hilt-navigation-compose` dependency was removed, and the light/dark placeholder screenshots are stored at `docs/artifacts/bootstrap-android-project/`.
