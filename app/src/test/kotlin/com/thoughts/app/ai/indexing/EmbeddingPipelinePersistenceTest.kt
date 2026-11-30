package com.thoughts.app.ai.indexing

import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.setup.AiReadiness
import com.thoughts.app.domain.setup.deriveAiReadiness
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * End-to-end embedding-stage persistence against a real temporary ObjectBox store.
 *
 * Nothing here loads a model: [FakeTextEmbedder] stands in for the runtime, so this suite proves the
 * storage contract (`INDEXED`, vectors, manifest markers and readiness) on the JVM.
 */
class EmbeddingPipelinePersistenceTest : ObjectBoxTestBase() {

  @Test
  fun aChunkedNoteBecomesIndexedWithPersistedVectorsAndMarkers() = runTest {
    val notes = noteRepository()
    val chunks = chunkRepository()
    val manifests = indexManifestRepository()
    val note = notes.create(note(bodyMarkdown = BODY, indexState = IndexState.CHUNKED))
    chunks.replaceForNote(note.id, listOf(chunk(note.id, ordinal = 0), chunk(note.id, ordinal = 1)))
    val embedder = FakeTextEmbedder()

    val result =
      EmbedNoteUseCase(
        noteRepository = notes,
        chunkRepository = chunks,
        embeddingRepository = embeddingRepository(),
        indexManifestRepository = manifests,
        textEmbedder = embedder,
        embeddingModelVersion = MODEL_VERSION,
        clock = { 12_345 },
      )
        .invoke(note.id)

    assertEquals(EmbedOutcome.INDEXED, result.outcome)
    assertEquals(2, result.chunkCount)
    assertEquals(IndexState.INDEXED, notes.get(note.id)?.indexState)

    reopenStore()

    val reloadedNote = noteRepository().get(note.id)
    assertEquals(IndexState.INDEXED, reloadedNote?.indexState)
    assertEquals(BODY, reloadedNote?.bodyMarkdown)

    val reloadedChunks = chunkRepository().getForNote(note.id)
    assertEquals(listOf(0, 1), reloadedChunks.map { it.ordinal })
    reloadedChunks.forEach { chunk ->
      val embedding = embeddingRepository().getByChunkAndModel(chunk.id, MODEL_ID)
      assertNotNull(embedding)
      assertEquals(EMBEDDING_DIMENSIONS, embedding!!.dimensions)
      assertEquals(12_345L, embedding.createdAt)
      assertArrayEquals(expectedVector(chunk.text), embedding.vector, 0.0f)
    }

    val manifest = indexManifestRepository().get()
    assertNotNull(manifest)
    assertEquals(MODEL_VERSION, manifest!!.embeddingModelId)
    assertEquals(EmbedNoteUseCase.HNSW_INDEX_VERSION, manifest.hnswIndexVersion)
    assertEquals(NoteChunker.CHUNKER_VERSION, manifest.chunkingVersion)
    assertEquals(0, manifest.lexicalScorerVersion)
    assertEquals(12_345L, manifest.lastIndexedNoteAt)
    assertNull(manifest.lastFullIndexAt)
  }

  @Test
  fun thePersistedMarkersMakeAskReadinessReadyWithoutSeeding() = runTest {
    val notes = noteRepository()
    val chunks = chunkRepository()
    val note = notes.create(note(bodyMarkdown = BODY, indexState = IndexState.CHUNKED))
    chunks.replaceForNote(note.id, listOf(chunk(note.id)))
    installPacks()
    val before = deriveAiReadiness(modelPackRepository().listAll(), indexManifestRepository().get())
    assertFalse("A fresh install has no usable index yet", before.ask.isReady)
    assertNotEquals(AiReadiness.READY, before.readiness)

    val result =
      EmbedNoteUseCase(
        noteRepository = notes,
        chunkRepository = chunks,
        embeddingRepository = embeddingRepository(),
        indexManifestRepository = indexManifestRepository(),
        textEmbedder = FakeTextEmbedder(),
        embeddingModelVersion = MODEL_VERSION,
        clock = { 12_345 },
      )
        .invoke(note.id)
    assertEquals(EmbedOutcome.INDEXED, result.outcome)

    val snapshot =
      deriveAiReadiness(modelPackRepository().listAll(), indexManifestRepository().get())

    assertTrue(snapshot.ask.isReady)
    assertEquals(AiReadiness.READY, snapshot.readiness)
  }

  @Test
  fun aSecondPassOverAnIndexedNoteIsSkippedAndKeepsTheStoredVectors() = runTest {
    val notes = noteRepository()
    val chunks = chunkRepository()
    val note = notes.create(note(bodyMarkdown = BODY, indexState = IndexState.CHUNKED))
    val written = chunks.replaceForNote(note.id, listOf(chunk(note.id)))
    val embedder = FakeTextEmbedder()
    val useCase =
      EmbedNoteUseCase(
        noteRepository = notes,
        chunkRepository = chunks,
        embeddingRepository = embeddingRepository(),
        indexManifestRepository = indexManifestRepository(),
        textEmbedder = embedder,
        embeddingModelVersion = MODEL_VERSION,
        clock = { 12_345 },
      )

    useCase.invoke(note.id)
    val callsAfterFirstPass = embedder.inputs.size
    val result = useCase.invoke(note.id)

    assertEquals(EmbedOutcome.SKIPPED, result.outcome)
    assertEquals(callsAfterFirstPass, embedder.inputs.size)
    assertNotNull(embeddingRepository().getByChunkAndModel(written.single().id, MODEL_ID))
  }

  @Test
  fun productionProviderPersistsTheFamilySeparatelyFromThePinnedTaskVersion() = runTest {
    val note = noteRepository().create(note(bodyMarkdown = BODY, indexState = IndexState.CHUNKED))
    val written = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id)))
    val pin = PinnedModelPacks.PRODUCTION.single { it.role == ModelPackRole.EMBEDDING }
    assertNotEquals(MODEL_ID, pin.version)
    val useCase = EmbeddingModule.provideEmbedNoteUseCase(
      noteRepository(), chunkRepository(), embeddingRepository(), indexManifestRepository(),
      FakeTextEmbedder(), PinnedModelPacks.PRODUCTION,
    )

    assertEquals(EmbedOutcome.INDEXED, useCase(note.id).outcome)
    reopenStore()

    assertNotNull(embeddingRepository().getByChunkAndModel(written.single().id, MODEL_ID))
    assertNull(embeddingRepository().getByChunkAndModel(written.single().id, pin.version))
    assertEquals(pin.version, indexManifestRepository().get()!!.embeddingModelId)
    assertEquals(IndexState.INDEXED, noteRepository().get(note.id)!!.indexState)
  }

  private suspend fun installPacks() {
    modelPackRepository()
      .upsert(
        ModelPack(
          role = ModelPackRole.LLM,
          runtime = ModelPackRuntime.LITERT_LM,
          format = ModelPackFormat.LITERTLM,
          version = "llm-test",
          fileName = "llm.litertlm",
          sizeBytes = 1,
          sha256 = "llm",
          sourceUrl = "https://example.invalid/llm",
          license = "Gemma",
          state = ModelPackState.INSTALLED,
          installedAt = 1_000,
        ),
      )
    modelPackRepository()
      .upsert(
        ModelPack(
          role = ModelPackRole.EMBEDDING,
          runtime = ModelPackRuntime.MEDIAPIPE_TEXT,
          format = ModelPackFormat.TFLITE,
          version = MODEL_ID,
          fileName = "embedding.tflite",
          sizeBytes = 1,
          sha256 = "embedding",
          sourceUrl = "https://example.invalid/embedding",
          license = "Gemma",
          state = ModelPackState.INSTALLED,
          installedAt = 1_000,
        ),
      )
  }

  private fun expectedVector(text: String): FloatArray =
    FloatArray(EMBEDDING_DIMENSIONS) { index -> (index + text.length).toFloat() }

  private fun chunk(noteId: Long, ordinal: Int = 0): Chunk =
    Chunk(
      noteId = noteId,
      ordinal = ordinal,
      text = "chunk $ordinal text",
      startOffset = ordinal * 10,
      endOffset = ordinal * 10 + "chunk $ordinal text".length,
      contentHash = "hash-$ordinal",
      indexVersion = NoteChunker.CHUNKER_VERSION,
    )

  private companion object {
    const val MODEL_ID = "embeddinggemma-300m"
    const val MODEL_VERSION = "embeddinggemma-300m-task-v1"
    const val BODY = "The launch review is on Friday and needs two demos."
  }
}
