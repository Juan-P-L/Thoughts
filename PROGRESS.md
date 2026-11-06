# Progress Log

## Current Verified State

- Repository root: `D:\Documents_main\Academico\Cursos\AntonioLeiva\AI_Expert\Thoughts_V2\my_thoughts`
- Standard startup path: `./init.sh` (run from Git Bash or WSL; `bash` is not on the default PowerShell PATH)
- Standard verification path: `./init.sh` (non-blocking: `gradlew --version` + `assembleDebug`), plus `./gradlew testDebugUnitTest` and `./gradlew connectedDebugAndroidTest` with an emulator running
- Current accepted feature: `bootstrap-android-project` (independent validation, `2026-11-06`)
- Current next ready feature: `app-navigation-shell`
- Current blocker: `none for the harness; model performance benchmark is required before AI feature validation`
- Last verified at: `2026-11-06`

## Stack As Built

- Single `:app` module, `namespace`/`applicationId` `com.thoughts.app`, `minSdk 29`, `compileSdk`/`targetSdk 37`.
- AGP `9.5.1`, Gradle `9.9.0`, built-in Kotlin `2.3.20`, Java toolchain 17, Compose BOM `2026.09.00`, Material 3.
- Hilt `2.60.1` (KSP `2.3.13`), ObjectBox `5.4.2` (via `com.android.legacy-kapt`), Navigation 3 `1.0.1`.
- LiteRT-LM `0.19.1`, MediaPipe `tasks-text` `1.2.2`, WorkManager `2.12.0`, DataStore `1.3.0`, kotlinx-serialization-json `1.12.0`.

## Session Log

### Session 004

- Date: `2026-11-06`
- Goal: Apply the validator follow-ups for `bootstrap-android-project` and record the independent acceptance.
- Completed: added `device_root`, `device_database`, `device_file` and `device_sharedpref` exclusions to both backup sections; moved `android:windowSoftInputMode` from `<application>` to `MainActivity`; made `PlaceholderScreenTest` resolve its expected copy from string resources; added `values-night` resources and a matching window background so the launch window follows the Compose light/dark palette; removed the unused `androidx.hilt:hilt-navigation-compose` dependency; captured `docs/artifacts/bootstrap-android-project/placeholder-en.png` and `placeholder-dark.png`; updated the spec, `ARCHITECTURE.md`, `PROGRESS.md` and `feature_list.json`.
- Verification run: `./gradlew :app:assembleDebug`, `:app:testDebugUnitTest`, `:app:connectedDebugAndroidTest`, `:app:lintDebug`, `./init.sh`, `aapt2 dump xmltree`/`resources`/`badging`, ADB install + cold launch + screenshot.
- Evidence captured: `BUILD SUCCESSFUL`; unit `tests="1" failures="0"`; instrumented `tests="1" failures="0"` on `Thoughts_Test(AVD)`; `aapt2` confirms `allowBackup=false`, no `INTERNET`, `windowSoftInputMode=0x10` on `MainActivity`, and all nine domains in both `cloud-backup` and `device-transfer`; lint exits `0` with 11 known warnings and 0 errors; the light and dark screenshots show the placeholder screen.
- Files or artifacts updated: `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/data_extraction_rules.xml`, `app/src/main/res/values/{colors,themes}.xml`, `app/src/main/res/values-night/{colors,themes}.xml`, `app/src/androidTest/kotlin/com/thoughts/app/ui/placeholder/PlaceholderScreenTest.kt`, `app/build.gradle.kts`, `gradle/libs.versions.toml`, `docs/artifacts/bootstrap-android-project/{placeholder-en,placeholder-dark}.png` (added), `ARCHITECTURE.md`, `docs/specs/bootstrap-android-project.md`, `PROGRESS.md`, `feature_list.json`.
- Known risk or unresolved issue: MediaPipe's transitive `datatransport` stack remains inert without `INTERNET`; cross-platform transfer to a non-Android device stays unconfigured until an iOS counterpart exists, and must then exclude the same domains.
- Next best step: implement `app-navigation-shell`.

### Session 003

- Date: `2026-11-06`
- Goal: Apply the independent validation (`revise`) repair brief for `bootstrap-android-project` and re-verify.
- Completed: `android:allowBackup="false"` plus `res/xml/data_extraction_rules.xml` excluding notes, databases, files, shared preferences and external files from cloud backup and device transfer; deleted the unused `res/xml/backup_rules.xml`; stripped the transitively merged `android.permission.INTERNET` with `tools:node="remove"`; corrected the spec's source paths, permission inventory and backup policy; documented the MediaPipe `datatransport` risk; aligned `androidxLifecycleViewmodelNav3` to `2.11.0`.
- Verification run: `./init.sh`, `./gradlew :app:assembleDebug`, `:app:testDebugUnitTest` and `:app:connectedDebugAndroidTest` with `--rerun-tasks`, `aapt2 dump badging`, `aapt2 dump xmltree AndroidManifest.xml`, `aapt2 dump resources`, manifest-merger blame report, ADB install + launch smoke test.
- Evidence captured: merged manifest and APK report `android:allowBackup=false` with `android:dataExtractionRules=@xml/data_extraction_rules` packaged and no `backup_rules` resource; APK permissions are `WAKE_LOCK`, `ACCESS_NETWORK_STATE`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE` and the dynamic-receiver permission, with no `INTERNET`; unit test `tests="1" failures="0"`, instrumented `tests="1" failures="0"`; app relaunched with zero crash-buffer entries.
- Files or artifacts updated: `app/src/main/AndroidManifest.xml`, `app/src/main/res/xml/data_extraction_rules.xml` (added), `app/src/main/res/xml/backup_rules.xml` (deleted), `gradle/libs.versions.toml`, `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `docs/specs/bootstrap-android-project.md`, `PROGRESS.md`, `feature_list.json`.
- Known risk or unresolved issue: MediaPipe's transitive `com.google.android.datatransport` telemetry stack is still in the APK; it cannot upload while `INTERNET` is stripped, but the decision must be revisited in `model-pack-download` / `embedding-pipeline`.
- Next best step: implement `app-navigation-shell`.

### Session 002

- Date: `2026-11-06`
- Goal: Implement `bootstrap-android-project`.
- Completed: Gradle wrapper and version catalog; `app` module with the full dependency set; `ThoughtsApplication` (`@HiltAndroidApp`), `MainActivity` (`@AndroidEntryPoint`), Navigation 3 shell with a single placeholder destination; `DESIGN.md`-based theme (colors, type scale, shapes); English and Spanish placeholder strings; `ARCHITECTURE.md`; hardened `init.sh`.
- Verification run: `./gradlew assembleDebug`, `./gradlew testDebugUnitTest`, `./gradlew connectedDebugAndroidTest`, `:app:dependencies` for `debugCompileClasspath` and `debugRuntimeClasspath`, `aapt2 dump badging`, ADB install + launch on the `Thoughts_Test` AVD, `./init.sh`.
- Evidence captured: all commands exited successfully; badging reports `com.thoughts.app` with `minSdkVersion:'29'` and `targetSdkVersion:'37'`; the placeholder screen renders (app bar "Thoughts", headline "Your notes, private and on-device", subtitle, baseline note); `init.sh` prints "Baseline verification passed."
- Files or artifacts updated: Gradle wrapper and scripts, `gradle/libs.versions.toml`, `app/**`, `init.sh`, `ARCHITECTURE.md`, `AGENTS.md`, `docs/technical-discovery.md`, `docs/specs/bootstrap-android-project.md`, `PROGRESS.md`, `feature_list.json`.
- Known risk or unresolved issue: the emulator currently also has a stale `com.example.thoughts` package installed from an earlier experiment; it is unrelated to this repo. ObjectBox runtime behavior (store creation, HNSW) is still unproven until `objectbox-domain-storage`.
- Next best step: implement `app-navigation-shell`.

### Session 001

- Date: `2026-11-06`
- Goal: Create the minimal startup harness after discovery.
- Completed: `AGENTS.md`, `init.sh`, `PROGRESS.md`, and `feature_list.json`.
- Verification run: JSON validation, dependency-id and cycle checks, and `init.sh` smoke test.
- Evidence captured: feature list parses as JSON; every dependency id exists; no dependency cycles; `init.sh` exits successfully in pre-bootstrap mode.
- Files or artifacts updated: `AGENTS.md`, `init.sh`, `PROGRESS.md`, `feature_list.json`.
- Known risk or unresolved issue: the model benchmark, Hugging Face gating for model downloads, ObjectBox beta license, lexical scorer quality, and MediaPipe `.task` loading still need verification.
- Next best step: implement `bootstrap-android-project`.

### Session 000

- Date: `2026-11-06`
- Goal: Complete product discovery for an offline, on-device AI notes app.
- Completed: `CONTEXT.md`, `docs/build-brief.md`, `docs/domain-model.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `DESIGN.md`, and Stitch reference assets.
- Verification run: discovery quality review; stack corrected to LiteRT-LM, MediaPipe Text Embedder, and ObjectBox.
- Evidence captured: discovery documents committed as `e8215a4`.
- Files or artifacts updated: discovery docs and design references.
- Known risk or unresolved issue: benchmark and licensing risks remain.
- Next best step: create the minimal harness.
