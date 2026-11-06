# Validation: objectbox-domain-storage

- Feature id: `objectbox-domain-storage`
- Spec: `docs/specs/objectbox-domain-storage.md`
- Date: `2026-11-07`
- Validator: independent `validator` role
- Verdict: `accept`
- Pre-verdict status: `passing` (self-verified by the implementer; not advanced to `accepted`)

## Commands Re-Run Independently

All Gradle commands ran through Git Bash with output redirected to a log file.

| Command | Exit | Evidence |
|---|---|---|
| `./gradlew :app:testDebugUnitTest --rerun` | `0` | `BUILD SUCCESSFUL in 3s`; JUnit XML totals 8 suites / 20 tests / 0 failures / 0 errors |
| `./gradlew :app:assembleDebug` | `0` | `BUILD SUCCESSFUL`; `app:assembleDebug UP-TO-DATE` |
| `./init.sh` | `0` | `BUILD SUCCESSFUL` + `Baseline verification passed.` |

## Test Evidence

`app/build/test-results/testDebugUnitTest/TEST-*.xml`:

- `AiRepositoryTest` 2
- `ChunkEmbeddingRepositoryTest` 4
- `IndexManifestRepositoryTest` 1
- `ModelPackRepositoryTest` 2
- `NoteRepositoryTest` 3
- `NoteTagRepositoryTest` 3
- `TagRepositoryTest` 4
- `ThoughtsShapesTest` 1

Total: 20 tests, 0 failures, 0 errors. Test names confirm the required behavior:
`aNoteTagRelationSurvivesAReopen`, `createReadAndUpdateSurviveAReopen`,
`softDeleteHidesTheNoteAndRestoreBringsItBack`, `purgeRemovesTheNoteTagsChunksAndEmbeddings`,
`getOrCreateIsCaseInsensitive`, `renameToAnExistingNameThrowsTagNameConflict`,
`a768FloatVectorRoundTripsThroughAReopen`, `invalidEmbeddingsAreRejectedBeforeTheyReachTheBox`,
`provenanceSurvivesSourceNotePurgeAndReopen`, `upsertReusesTheSingleManifestRow`,
`upsertKeepsOnePackPerRole`.

The task is a host-JVM task (`src/test`; `ObjectBoxTestBase` opens
`MyObjectBox.builder().directory(tempDir).build()`), so the no-device requirement is satisfied even
though an emulator happened to be attached.

## HNSW And Model Evidence

Generated `app/build/generated/source/kapt/debug/com/thoughts/app/data/objectbox/entity/MyObjectBox.java`:

```java
entityBuilder.property("vector", PropertyType.FloatVector)
        .id(5, 2511907683469608083L)
        .flags(PropertyFlags.INDEXED)
        .indexId(6, 8069741527710584427L)
        .hnswParams(768, null, null, null, HnswDistanceType.Cosine, null, null);
```

`app/objectbox-models/default.json`:

- 10 entities registered.
- `EmbeddingEntity.vector`: `type: 28`, `indexId`, `flags: 8`.
- `TagEntity.normalizedName`: `flags: 2080` (unique/indexed).
- `AiJobEntity.sourceNoteIds`: `type: 27` (`LongVector`).

Entity source: `@HnswIndex(dimensions = 768, distanceType = VectorDistanceType.COSINE) var vector: FloatArray? = null`.

## Checklist Results

- testing-setup skill loaded; ObjectBox-specific JVM temporary-directory deviation recorded.
- Scope discipline: no UI, ViewModel, Compose, chunking, embedding generation, HNSW query, Flow, DataStore, WorkManager, export/import, or AI runtime.
- Domain purity: zero `io.objectbox` / `android` / `androidx` / `dagger` / data-layer imports under `domain/`.
- Ten entities each have an entity, mapper, and repository surface; explicit `NoteTagEntity` join survives reopen.
- Embedding is a 768-length `FloatArray` with COSINE HNSW; wrong-length, wrong-dimension, and null vectors are rejected before persistence.
- `purge`, tag delete, and chunk replacement run through `store.callInTx` (rollback on exception); tests prove the invariants.
- No permission, network, backup, telemetry, release-signing, dependency, or version-catalog change.
- `app/objectbox-jni-windows-x64.dll` matched by `.gitignore:38 objectbox-jni-*.dll`; `app/objectbox-models/default.json` is not ignored.
- `ARCHITECTURE.md`, `docs/technical-discovery.md`, `docs/risks-and-open-questions.md`, `PROGRESS.md`, and `feature_list.json` reflect the storage layer and evidence.

## Findings

- Blocking: none.
- Critical / High / Medium: none.
- Non-blocking notes:
  - `app/objectbox-models/` was untracked before this commit and must be included with the new sources (it is).
  - `TagRepository.create` also throws `TagNameConflictException` on duplicate names, beyond the required rename case; harmless and consistent with case-insensitive identity.
