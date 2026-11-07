# Feature Implementation Spec: Persist the domain model in ObjectBox

## Source Feature

- `id`: `objectbox-domain-storage`
- `area`: `data`
- `depends_on`: `bootstrap-android-project` (`accepted`)
- `status`: `not_started` at planning time
- `source`: `feature_list.json`

## Relevant Skills

Load these before implementing or validating. Paths are repository-relative.

Required:

- `.agents/skills/testing-setup/SKILL.md` - required. Follow *Step 1* (inventory the current JUnit 4 setup), *Step 5* (unit tests for repositories and data classes) and *Step 7* (database tests), with one documented deviation: this repo uses ObjectBox, not SQLite/Room, so the database suite is a **local JVM ObjectBox test** using a temporary directory, not an in-memory SQLite database and not an emulator test.

Reference only, not required for this slice:

- `.agents/skills/android-cli/SKILL.md` - only if the implementer chooses to re-run `connectedDebugAndroidTest` as a regression check. The feature's required tests must not need an emulator.

Gap: there is no ObjectBox, Room, or database skill under `.agents/skills/`. The authoritative references for this slice are the ObjectBox docs already consulted for planning: [Android local unit tests](https://docs.objectbox.io/android/android-local-unit-tests.md), [Entity annotations](https://docs.objectbox.io/entity-annotations.md), [On-device vector search](https://docs.objectbox.io/on-device-vector-search.md), and [Kotlin support](https://docs.objectbox.io/kotlin-support.md). Record the missing skill in `PROGRESS.md` if it causes any rediscovery.

## Goal

Turn the empty `domain/` and `data/` packages into the app's durable storage layer. After this feature, every entity in `docs/domain-model.md` has a pure-Kotlin domain model, an ObjectBox entity, a mapper, and a repository CRUD surface: Notes, Tags, NoteTag relations, Chunks, Embeddings (including the 768-dimension HNSW-annotated vector), AI Jobs, AI Results, AI Sources, Model Packs, and the Index Manifest. A Hilt module provides one `BoxStore` for the app, and local JVM tests prove persistence and the relation surviving a database reopen without an emulator.

This is the schema and repository foundation for every later notes, indexing, retrieval, AI provenance, model-setup, and export/import feature. It adds no UI and no AI runtime behavior.

## Non-Goals

- No Compose screens, ViewModels, UI state, or navigation changes (`note-editor-crud`, `tag-management-and-filtering`).
- No chunking algorithm, embedding generation, indexing state machine, WorkManager indexing, HNSW nearest-neighbor query API, lexical scorer, or hybrid ranking (`note-chunking-and-index-state`, `embedding-pipeline`, `hnsw-semantic-retrieval`, `lexical-scorer`, `hybrid-ranking`). The HNSW annotation must compile and the vector must persist; querying it is a later feature.
- No DataStore preferences or `AppSettings`; `docs/technical-discovery.md` keeps DataStore for simple preferences, which no feature needs yet.
- No export/import ZIP serialization (`export-import-backup`), no backup-rule change, no new permission.
- No AI Readiness derivation, model download, or model file I/O (`model-pack-download`, `ai-readiness-states`).
- No reactive/Flow query surface yet. Repositories expose suspending CRUD only; observation is added by the UI feature that needs it, so this slice does not add `objectbox-kotlin` or an unverified Flow extension.
- No schema migrations beyond committing the initial ObjectBox model file.
- No Room, SQLite sidecar, or second database.

## Job Story

When I am building the notes, indexing, or AI features,
I want the whole domain model already persisted behind repository interfaces,
so I can add behavior without redefining entities, schema, mappings, or test database plumbing.

## Users And Permissions

- Developer/agent: can run ObjectBox JVM tests on the development machine and build the debug APK.
- App user: no visible change in this slice; the database is created lazily when a later feature first injects a repository.
- Permissions: unchanged from `bootstrap-android-project` - no `INTERNET`, `allowBackup="false"`, no storage permission.
- Data leaving the device: none. The ObjectBox database lives in the app's private data directory and is already excluded from Auto Backup by `res/xml/data_extraction_rules.xml`.

## Acceptance Scenarios

### Scenario 1: Note CRUD and soft delete

Given an empty ObjectBox store
When I create a Note, read it by id, update its title/body, and close and reopen the store
Then the updated Note is still readable, `listActive()` returns it, a soft delete removes it from `listActive()` while keeping the row, and `purge()` removes the row plus its tags, chunks, and embeddings.

### Scenario 2: Tag CRUD with case-insensitive identity

Given an empty store
When I create `Work`, read it, update it, and call `getOrCreate("work")`
Then the existing tag is returned, not a second row; deleting the tag removes its NoteTag links and keeps the Notes.

### Scenario 3: Note-tag relation survives a reopen

Given a Note and a Tag
When I add the tag to the note, close the BoxStore, and reopen it against the same directory
Then `tagsForNote(noteId)` still returns the tag and `noteIdsForTag(tagId)` still returns the note.

### Scenario 4: Chunks and the HNSW embedding vector persist

Given a Note
When `replaceForNote()` writes chunks and I put an Embedding with a 768-float vector
Then the chunks and vector round-trip through a reopen, the generated ObjectBox model records the
HNSW index on `EmbeddingEntity.vector`, generated `MyObjectBox.java` carries
`.hnswParams(768, ..., HnswDistanceType.Cosine, ...)`, and an embedding with a non-768-length or
null vector is rejected before it reaches the box.

### Scenario 5: AI provenance round-trips independently of Notes

Given an AI Job, an AI Result, and an AI Source pointing at a Note and Chunk
When I persist them, then purge the source Note, close and reopen the store
Then the job, result, and source still exist and the source still exposes `noteId`, `rank`, `excerpt`, and `noteTitleSnapshot`; no cascade deletes provenance.

### Scenario 6: Model packs and index manifest round-trip

Given an empty store
When I upsert a `LLM` pack and an `EMBEDDING` pack, and upsert the Index Manifest twice
Then `getByRole()` returns one pack per role, `listAll()` returns two, and `get()` returns a single manifest with the last upserted values.

### Scenario 7: Verification runs without a device

Given no emulator is running
When I run `./gradlew :app:testDebugUnitTest`
Then every ObjectBox repository test runs against a temporary local database directory and passes using the ObjectBox desktop native library supplied for local unit tests.

## Repository Research

### Files Inspected

- `AGENTS.md` - one-feature-at-a-time, skill loading, verification surfaces, definition of done.
- `PROGRESS.md` - `app-navigation-shell` accepted; next ready feature is this one; ObjectBox runtime is explicitly still unproven.
- `feature_list.json` - this feature's scope and three verification items; adjacent features depend on this storage foundation.
- `CONTEXT.md` - `Note`, `Generated Note`, `Tag`, `Chunk`, `Embedding`, `AI Job`, `AI Result`, `AI Source`, `Model Pack`, `Index Manifest` terminology and rejected terms.
- `docs/domain-model.md` - authoritative fields, relationships, states, and invariants for every entity planned here.
- `docs/technical-discovery.md` - ObjectBox + HNSW decision, UTC timestamps, `@HnswIndex(dimensions = 768, distanceType = COSINE)`, local data budget, testing expectations.
- `ARCHITECTURE.md` - `domain/` is pure Kotlin; `data/` owns ObjectBox entities and repository implementations; dependency direction `ui -> feature -> domain <- data`; configuration cache stays off; codegen uses `com.android.legacy-kapt`.
- `DESIGN.md` - read for impact; no UI is added by this slice.
- `docs/specs/bootstrap-android-project.md`, `docs/specs/app-navigation-shell.md` - spec format, as-built build constraints, accepted evidence style.
- `app/build.gradle.kts` - ObjectBox Android dependency and plugin are applied, but there is no processor alias, no `objectbox { }` block, and no entities yet.
- `gradle/libs.versions.toml` - ObjectBox `5.4.2`; JUnit 4 and `kotlinx-coroutines-test` already present.
- `gradle.properties` - configuration cache disabled for ObjectBox 5.x; screenshot/test-suite flags unrelated to this slice.
- `app/src/main/kotlin/com/thoughts/app/ThoughtsApplication.kt` - `@HiltAndroidApp` with no modules or provided dependencies yet.
- `app/src/main/kotlin/com/thoughts/app/MainActivity.kt` - `@AndroidEntryPoint`; no data consumer exists.
- `app/src/main/res/xml/data_extraction_rules.xml` - ObjectBox data is already excluded from backup.
- `.gitignore` - does not ignore `objectbox-models/`, so the generated model file can be committed.
- `init.sh` - non-blocking `gradlew --version` + `assembleDebug`; unchanged by this feature.
- `app/src/test/kotlin/com/thoughts/app/ui/theme/ThoughtsShapesTest.kt` - the only existing JVM test; JUnit 4 style.
- `.agents/skills/` - inspected; there is no ObjectBox/database skill.

### Existing Patterns To Follow

- Single `:app` module; packages under `com.thoughts.app` as bounded in `ARCHITECTURE.md`.
- `domain/` must not import ObjectBox, Android, Hilt, or AI runtime types. ObjectBox annotations live only in `data/`.
- Hilt for DI; existing `@HiltAndroidApp` / `@AndroidEntryPoint` are already wired.
- Timestamps are UTC. Use `Long` epoch milliseconds in both domain and entity models for a direct mapping.
- Tests are JUnit 4; `kotlinx-coroutines-test` is already a `testImplementation`.
- Keep the durable build constraints: `org.gradle.configuration-cache=false`, ObjectBox codegen via `com.android.legacy-kapt`, no release-signing or backup changes.

### Current Gaps

- No `domain/` or `data/` source files, entities, mappers, repositories, or Hilt modules.
- ObjectBox annotation processing has never run in this repo; `MyObjectBox` and `objectbox-models/default.json` do not exist.
- No local JVM ObjectBox test base, no temporary database lifecycle, and no proof that the desktop native library resolves on this Windows machine.
- No ObjectBox processor alias in the version catalog if the plugin does not wire it under AGP 9 + legacy-kapt.
- No repository for the note-tag join, so no relation can survive a reopen yet.

## Technical Approach

1. **Domain models (pure Kotlin).** Create `domain/model/` models and enums exactly matching `docs/domain-model.md`:
   - `Note(id, title, bodyMarkdown, origin, createdAt, updatedAt, deletedAt, indexState, aiResultId)`
   - `Tag(id, name, createdAt)`
   - `NoteTag(id, noteId, tagId, createdAt)`
   - `Chunk(id, noteId, ordinal, text, startOffset, endOffset, contentHash, indexVersion)`
   - `Embedding(id, chunkId, modelId, dimensions, vector, createdAt)`
   - `AiJob(id, action, scope, sourceNoteIds, presetId, userPrompt, llmModelVersion, embeddingModelVersion, promptTemplateVersion, createdAt, state, error)`
   - `AiResult(id, jobId, contentMarkdown, createdAt, savedNoteId, completedAt)`
   - `AiSource(id, resultId, noteId, chunkId, rank, excerpt, noteTitleSnapshot)`
   - `ModelPack(id, role, runtime, format, version, fileName, sizeBytes, sha256, sourceUrl, license, installedAt, state)`
   - `IndexManifest(embeddingModelId, chunkingVersion, lexicalScorerVersion, hnswIndexVersion, lastFullIndexAt, lastIndexedNoteAt)`
   - Enums: `NoteOrigin`, `IndexState`, `AiAction`, `AiScope`, `AiJobState`, `ModelPackRole`, `ModelPackRuntime`, `ModelPackFormat`, `ModelPackState`.
   - `DomainException`-style `TagNameConflictException` for case-insensitive duplicate renames. No ObjectBox or Android imports in this package.
2. **ObjectBox entities (`data/objectbox/entity/`).** Mirror the domain fields with `@Entity` data classes, `@Id var id: Long = 0`, and defaults on every constructor parameter. Use `@Index` on query fields (`Note.updatedAt`, `Note.deletedAt`, `Chunk.noteId`, `Embedding.chunkId`, `Embedding.modelId`, `NoteTag.noteId`, `NoteTag.tagId`, `AiResult.jobId`, `AiSource.resultId`, `ModelPack.role`). Use a unique, normalized tag name (`@Unique normalizedName`) and keep the display `name`.
   - `EmbeddingEntity.vector: FloatArray? = null` carries `@HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE)` from `io.objectbox.annotation.HnswIndex` / `io.objectbox.annotation.VectorDistanceType`.
   - Do **not** use `ToMany`/`ToOne`; the note-tag join is an explicit `NoteTagEntity` so there is no relation initialization magic in JVM tests and tag filtering/export stay explicit.
   - `AiJob.sourceNoteIds` is `LongArray` (ObjectBox property) and maps to `List<Long>` in the domain.
3. **Mappers (`data/objectbox/mapper/`).** Extension functions `toEntity()` / `toDomain()` per model. Keep IDs and timestamps direct. Validate the embedding invariant in the repository mapper path: vector non-null and exactly `dimensions` floats (768 in the MVP), otherwise fail with `IllegalArgumentException` before `put()`.
4. **Repositories.** Domain interfaces in `domain/repository/`; implementations in `data/repository/`. All operations are `suspend` and run on an injected `CoroutineDispatcher`. Multi-entity writes use `store.runInTx { }`:
   - `NoteRepository`: create, update, get, listActive, softDelete, restore, purge. `purge()` deletes the note's NoteTags, Chunks and Embeddings and the Note atomically; AI Sources are not deleted.
   - `TagRepository`: create, getOrCreate (case-insensitive), get, findByName, listAll, update (rename; surface `TagNameConflictException`), delete (removes links, keeps notes).
   - `NoteTagRepository`: add (idempotent), remove, tagsForNote, noteIdsForTag, deleteForNote. No duplicate `(noteId, tagId)` rows.
   - `ChunkRepository`: replaceForNote (atomic replacement; deletes old chunks and their embeddings), getForNote, deleteForNote.
   - `EmbeddingRepository`: put, getByChunkAndModel, deleteForChunk, deleteForModel. No nearest-neighbor query in this slice.
   - `AiRepository`: create/update/get job, create/update/get result, resultForJob, addSource, sourcesForResult.
   - `ModelPackRepository`: upsert (one row per role), getByRole, listAll, delete.
   - `IndexManifestRepository`: get (single row), upsert (reuses the existing id).
   - Repositories persist the model as passed; timestamp and `indexState` transitions belong to the feature that owns them.
5. **Hilt (`data/di/`).** `DatabaseModule` provides one `@Singleton BoxStore` from `MyObjectBox.builder().androidContext(context).build()` and a named `@IoDispatcher`; an abstract `RepositoryModule` `@Binds` every interface to its implementation. The store is built lazily on first injection; nothing in this slice injects it at app startup.
6. **Build wiring.** Add an `io.objectbox:objectbox-processor` catalog alias only if the ObjectBox Gradle plugin does not add it automatically under `com.android.legacy-kapt`. Keep `objectbox-android` as the app dependency. Commit the generated `objectbox-models/default.json`; do not hand-edit or delete it. If local JVM tests fail with `UnsatisfiedLinkError`, add the host-native `io.objectbox:objectbox-windows` (or OS-equivalent) as a `testImplementation` and record the reason; the ObjectBox plugin is documented to add it automatically.
7. **Tests.** Add an ObjectBox test base under `app/src/test/kotlin/com/thoughts/app/data/` that opens `MyObjectBox.builder().directory(tempDir).build()`, closes before deleting, and supports an explicit reopen for Scenario 3. Use `runTest` with `Dispatchers.Unconfined` (or a test dispatcher) so no real device is required.

### As-Built Findings And Deviations

- **Processor and host native library were wired by the ObjectBox plugin.** No `objectbox-processor` catalog alias and no explicit `io.objectbox:objectbox-windows` `testImplementation` were needed. `com.android.legacy-kapt` ran the processor, and the plugin copied `app/objectbox-jni-windows-x64.dll` for local JVM tests.
- **The host native library is not committed.** A narrow `.gitignore` rule (`objectbox-jni-*.dll`) keeps the generated Windows DLL out of version control; the ObjectBox plugin recreates it for local test runs.
- **Model file path is `app/objectbox-models/default.json`.** The plugin writes it next to the app module, and it is committed as the schema baseline.
- **HNSW evidence lives in generated code, not the model JSON.** ObjectBox `5.4.2` records the `vector` property as indexed (`indexId`, indexed flag) in `objectbox-models/default.json`, but the dimensions and distance type are emitted only into generated `MyObjectBox.java` as `.hnswParams(768, null, null, null, HnswDistanceType.Cosine, null, null)`. Evidence must quote the generated Java file.
- **Transaction helper uses `callInTx`, not `runInTx`, because the helper returns a value.** `store.runInTx` cannot return the repository result. `store.callInTx(Callable)` has the same rollback-on-exception semantics (`callInTxNoException` does not) and rethrows runtime exceptions such as `TagNameConflictException` unwrapped.


## Expected File Changes

- `app/src/main/kotlin/com/thoughts/app/domain/model/*.kt` - create; pure-Kotlin models and enums.
- `app/src/main/kotlin/com/thoughts/app/domain/repository/*.kt` - create; repository interfaces and `TagNameConflictException`.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/entity/*.kt` - create; ten `@Entity` classes including `NoteTagEntity` and the HNSW-annotated `EmbeddingEntity`.
- `app/src/main/kotlin/com/thoughts/app/data/objectbox/mapper/*.kt` - create; entity/domain mapping.
- `app/src/main/kotlin/com/thoughts/app/data/repository/*.kt` - create; repository implementations.
- `app/src/main/kotlin/com/thoughts/app/data/di/DatabaseModule.kt`, `RepositoryModule.kt` - create; `BoxStore`, dispatcher, and bindings.
- `app/src/test/kotlin/com/thoughts/app/data/ObjectBoxTestBase.kt` - create; temporary store open/close/reopen/cleanup.
- `app/src/test/kotlin/com/thoughts/app/data/NoteRepositoryTest.kt`, `TagRepositoryTest.kt`, `NoteTagRepositoryTest.kt` - create; required CRUD and reopen coverage.
- `app/src/test/kotlin/com/thoughts/app/data/ChunkEmbeddingRepositoryTest.kt`, `AiRepositoryTest.kt`, `ModelPackRepositoryTest.kt`, `IndexManifestRepositoryTest.kt` - create; round-trip coverage for the remaining entities.
- `app/build.gradle.kts`, `gradle/libs.versions.toml` - modify only if the ObjectBox processor or host-native test dependency must be declared explicitly. As built: no change was needed; the ObjectBox plugin wired both.
- `app/objectbox-models/default.json` - generated at `app/objectbox-models/default.json` (not the repository root); commit this schema baseline.
- `.gitignore` - modified; ignore the plugin-copied host-native test library with `objectbox-jni-*.dll` (for example `app/objectbox-jni-windows-x64.dll`).
- `ARCHITECTURE.md` - update; data schema, package contents, DI, test surface, model-file policy.
- `docs/technical-discovery.md` - update; record the explicit `NoteTag` join, Long epoch-millis timestamps, JVM ObjectBox testing, and the deferred HNSW query.
- `docs/risks-and-open-questions.md` - update; mark the ObjectBox schema question resolved and record any remaining codegen/native risk.
- `PROGRESS.md`, `feature_list.json` - update; verification evidence and status (not by the planner).

## Visual Design Impact

- UI involved: no.
- Design source: `DESIGN.md` reviewed; no visual tokens or screens are added.
- Screens or states affected: none.
- New design artifact required: no.

## Durable Documentation Impact

- `ARCHITECTURE.md`: update - this feature establishes the persistent schema, the `domain/model` + `data/objectbox` split, repository boundaries, the Hilt database module, and the JVM ObjectBox test surface.
- `CONSTRAINTS.md`: not needed - the durable rules (domain stays ObjectBox-free, one database, configuration cache off, model file committed) fit `ARCHITECTURE.md`; do not create a second rules file.
- `AGENTS.md`: not needed - no startup path, command, or workflow rule changes; `testDebugUnitTest` already covers JVM tests.
- Other docs: `docs/technical-discovery.md` and `docs/risks-and-open-questions.md` for the storage decisions above; `PROGRESS.md` and `feature_list.json` for evidence.

## Risks And Mitigations

- **ObjectBox codegen under AGP 9 built-in Kotlin.** This is the first feature with `@Entity` classes. `com.android.legacy-kapt` is applied, but the ObjectBox processor has never run here. Mitigation: confirm `MyObjectBox` and `objectbox-models/default.json` are generated on the first `assembleDebug`; if not, add `kapt(libs.objectbox.processor)` and record the deviation. Do not switch to ObjectBox 6/KSP in this slice.
- **Local JVM native library.** ObjectBox local unit tests need a desktop native library; the plugin normally adds the host library automatically. Mitigation: prove one test on Windows first; if it fails with `UnsatisfiedLinkError`, add `io.objectbox:objectbox-windows` as a test dependency, record it, and keep tests device-free. Never replace the required JVM tests with emulator-only tests.
- **HNSW annotation API drift.** The exact import and nullability of `FloatArray` matter. Mitigation: follow the ObjectBox vector-search and Kotlin examples, keep `vector` nullable only at the entity boundary, and treat the generated model JSON as the compile proof. Do not add a nearest-neighbor query in this feature.
- **ObjectBox model-file conflicts.** The model file records UIDs and indexes; regenerating or deleting it can break schema evolution. Mitigation: commit the first generated file, never hand-edit it, and change the schema only through annotations in later features.
- **Unsupported Kotlin property types.** `List<Long>` is not an ObjectBox property. Mitigation: use `LongArray` for `sourceNoteIds`, `FloatArray` for the vector, and mappers to domain lists.
- **Entity/domain leakage.** It is tempting to annotate domain models directly. Mitigation: entity classes and ObjectBox imports stay under `data/objectbox`; a validator check enforces `domain/` purity.
- **Multi-entity integrity.** ObjectBox has no foreign keys. Mitigation: use `runInTx` for purge, tag delete, chunk replacement, and embedding deletion; prove with tests.
- **Windows file locks in tests.** A store that is still open can block temporary-directory cleanup. Mitigation: always `close()` before `BoxStore.deleteAllFiles` and make the reopen test explicit about close/open order.

## Implementation Plan

1. Load `testing-setup` and run `./init.sh` to confirm the baseline.
2. Add the domain models, enums, repository interfaces, and `TagNameConflictException`.
3. Add the ten ObjectBox entities (including `NoteTagEntity` and the HNSW `EmbeddingEntity`), run `assembleDebug`, and confirm `MyObjectBox` plus `objectbox-models/default.json` are generated; fix processor wiring if needed.
4. Add mappers and repository implementations with transactional multi-entity operations.
5. Add `DatabaseModule` / `RepositoryModule` and confirm Hilt compiles.
6. Add the local ObjectBox test base and all repository tests; make `:app:testDebugUnitTest` green without an emulator.
7. Verify the note-tag reopen scenario and the generated HNSW model entry; capture the evidence.
8. Update `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, and `feature_list.json`.

## Implementation Tasks

- [x] Run `./init.sh` and record the green baseline.
- [x] Create pure-Kotlin domain models, enums, and repository interfaces.
- [x] Create the ten ObjectBox entities with indexes, explicit NoteTag join, and the 768-dim COSINE HNSW vector.
- [x] Build once, confirm `MyObjectBox` and `objectbox-models/default.json`, and commit the model file.
- [x] Create mappers and repository implementations with transactional multi-entity invariants.
- [x] Add the Hilt `BoxStore`/dispatcher module and repository bindings.
- [x] Add the JVM ObjectBox test base with temp-directory lifecycle and reopen support.
- [x] Write Note and Tag CRUD tests, the note-tag reopen test, and round-trip tests for Chunk/Embedding/AI/ModelPack/IndexManifest.
- [x] Run `:app:testDebugUnitTest` and `./init.sh`; capture the output.
- [x] Update the durable docs, `PROGRESS.md`, and `feature_list.json` with evidence.

## Verification Plan

Map each `feature_list.json` verification item to a concrete command:

- **"ObjectBox tests cover create, read, update, and delete for Note and Tag."**
  `./gradlew :app:testDebugUnitTest --tests "com.thoughts.app.data.NoteRepositoryTest" --tests "com.thoughts.app.data.TagRepositoryTest"`
  Expected: green, with tests for create/read/update/soft-delete+purge and tag create/read/update/delete, plus case-insensitive `getOrCreate`.
- **"A note-tag relation survives a database reopen."**
  `./gradlew :app:testDebugUnitTest --tests "com.thoughts.app.data.NoteTagRepositoryTest"`
  Expected: the test adds a relation, closes the store, reopens the same directory, and asserts both directions; it must not delete the directory between close and reopen.
- **"The embedding vector property and HNSW annotation compile."**
  `./gradlew :app:assembleDebug`
  Expected: success, `MyObjectBox` generated, `objectbox-models/default.json` lists the indexed
  `EmbeddingEntity.vector` property, and generated `MyObjectBox.java` contains
  `.hnswParams(768, null, null, null, HnswDistanceType.Cosine, null, null)`. Record both excerpts.
- **Baseline:** `./init.sh` exits `0` and still runs only `gradlew --version` + `assembleDebug`; it must not start an emulator or long-running process.
- **Full JVM suite:** `./gradlew :app:testDebugUnitTest` exits `0` with no emulator running.
- **Optional regression:** if an emulator is already available, `./gradlew :app:connectedDebugAndroidTest` must still pass; it is not a required gate for this feature and must not be used as a substitute for the JVM ObjectBox tests.
- No persistent E2E harness applies: this feature adds no user-visible flow, routing, API, or authentication behavior. The required verification is the JVM ObjectBox suite plus the model-file inspection.

## Evidence To Capture

- `:app:testDebugUnitTest` result lines and the per-test names proving Note/Tag CRUD, the note-tag reopen, and the remaining entity round-trips.
- The `assembleDebug` success line, the `objectbox-models/default.json` excerpt showing the indexed
  `EmbeddingEntity.vector` property, and the generated `MyObjectBox.java` excerpt showing
  `.hnswParams(768, null, null, null, HnswDistanceType.Cosine, null, null)`.
- `./init.sh` exit status and the "Baseline verification passed." line.
- Confirmation that no emulator/device was attached for the required test run.
- Any deviation: explicit `objectbox-processor` or host-native test dependency, exact model-file path, and the reason.
- `feature_list.json` evidence entries and the `PROGRESS.md` session log.

## Validator Checklist

- [ ] Implementer and validator loaded `.agents/skills/testing-setup/SKILL.md` and recorded the ObjectBox-specific deviation.
- [ ] Implementation stays inside this feature's scope: no UI, ViewModels, chunking, embedding generation, HNSW query, Flow observation, DataStore, export/import, or AI runtime code.
- [ ] `domain/` contains no ObjectBox, Android, Hilt, or AI runtime imports.
- [ ] All ten domain entities have an ObjectBox entity, mapper, and repository surface; the note-tag join is explicit and survives a reopen.
- [ ] The embedding vector is a 768-float `FloatArray` with a COSINE HNSW annotation, and invalid dimensions/null vectors are rejected.
- [ ] Note and Tag CRUD tests pass on the JVM with no device, and the multi-entity invariants (purge, tag delete, chunk replacement) are transactional.
- [ ] `objectbox-models/default.json` is committed and the HNSW entry is verifiable in generated
  `MyObjectBox.java`; no schema file was hand-edited or deleted.
- [ ] `./init.sh` and the full `:app:testDebugUnitTest` suite are green; any optional instrumented run is reported separately.
- [ ] No permission, network, backup, telemetry, or release-signing change was introduced.
- [ ] `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, and `feature_list.json` reflect the storage layer and evidence.
- [ ] `feature_list.json` status was not advanced to `passing`/`accepted` without the required evidence.
