package com.thoughts.app.ai

import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.indexing.EmbedOutcome
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.ModelPackRole
import org.junit.Assert.assertNotNull
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import com.thoughts.app.ai.work.EmbeddingWorker
import java.util.concurrent.TimeUnit
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.thoughts.app.ai.work.EmbeddingWorkNames
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Model-free WorkManager coverage for the embedding stage.
 *
 * The EMBEDDING pack is always absent here, so the worker can never load a model: it resolves the
 * production `AiEntryPoint`, runs the real `EmbedNoteUseCase`, and fails with a non-retryable
 * "pack not installed" error. That proves unique-work naming/`REPLACE`/`KEEP`, cancellation, and
 * the invariant that a missing pack never writes `INDEXED` or an embedding.
 */
@RunWith(AndroidJUnit4::class)
class EmbeddingWorkSchedulingTest {

  private val context: Context = ApplicationProvider.getApplicationContext()
  private val workManager: WorkManager = WorkManager.getInstance(context)
  private val entryPoint: AiEntryPoint =
    EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)

  @Before
  fun setUp() {
    cancelAllWork()
    clearLibrary()
    clearAiSetup()
  }

  @After
  fun tearDown() {
    cancelAllWork()
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun aMissingEmbeddingPackFailsTheWorkAndNeverWritesIndexed() = runBlocking {
    val planted = seedChunkedNote(chunkCount = 2)

    entryPoint.embeddingScheduler().embedNote(planted.note.id)

    val name = EmbeddingWorkNames.forNote(planted.note.id)
    assertEquals(1, workManager.getWorkInfosForUniqueWork(name).get().size)

    val finished = awaitFinished(name)

    assertEquals(WorkInfo.State.FAILED, finished.state)
    assertEquals(IndexState.CHUNKED, notesRepository().get(planted.note.id)?.indexState)
    assertTrue(planted.chunkIds.isNotEmpty())
    planted.chunkIds.forEach { chunkId ->
      assertNull(
        entryPoint.embeddingRepository().getByChunkAndModel(chunkId, MODEL_ID),
      )
    }
    val manifest = entryPoint.indexManifestRepository().get()
    assertTrue(
      "A failed pass must not publish index markers",
      manifest == null || manifest.embeddingModelId.isBlank() || manifest.hnswIndexVersion == 0,
    )
  }

  @Test
  fun reschedulingTheSameNoteReplacesThePendingWork() = runBlocking<Unit> {
    val planted = seedChunkedNote()

    entryPoint.embeddingScheduler().embedNote(planted.note.id)
    entryPoint.embeddingScheduler().embedNote(planted.note.id)

    val name = EmbeddingWorkNames.forNote(planted.note.id)
    assertEquals(1, workManager.getWorkInfosForUniqueWork(name).get().size)
    workManager.cancelUniqueWork(name).result.get()
  }

  @Test
  fun cancellingTheUniqueWorkNeverIndexesTheNote() = runBlocking {
    val planted = seedChunkedNote(chunkCount = 2)
    val name = EmbeddingWorkNames.forNote(planted.note.id)

    entryPoint.embeddingScheduler().embedNote(planted.note.id)
    assertTrue(workManager.getWorkInfosForUniqueWork(name).get().isNotEmpty())

    workManager.cancelUniqueWork(name).result.get()

    val finished = awaitFinished(name)
    // A worker that already started can legitimately finish as FAILED; the invariant is no index.
    assertTrue(
      "Expected CANCELLED or FAILED, was ${finished.state}",
      finished.state == WorkInfo.State.CANCELLED || finished.state == WorkInfo.State.FAILED,
    )
    assertEquals(IndexState.CHUNKED, notesRepository().get(planted.note.id)?.indexState)
    planted.chunkIds.forEach { chunkId ->
      assertNull(entryPoint.embeddingRepository().getByChunkAndModel(chunkId, MODEL_ID))
    }
  }

  @Test
  fun theBacklogRequestIsUniqueAndCancellable() = runBlocking<Unit> {
    val scheduler = entryPoint.embeddingScheduler()

    scheduler.embedPending()
    scheduler.embedPending()

    val infos = workManager.getWorkInfosForUniqueWork(EmbeddingWorkNames.BACKLOG).get()
    assertEquals(1, infos.size)
    workManager.cancelUniqueWork(EmbeddingWorkNames.BACKLOG).result.get()
  }

  @Test
  fun backlogKeepsAnExistingPerNoteRequest() = runBlocking {
    val planted = seedChunkedNote()
    val name = EmbeddingWorkNames.forNote(planted.note.id)
    val existing = OneTimeWorkRequestBuilder<EmbeddingWorker>()
      .setInputData(EmbeddingWorker.noteInput(planted.note.id))
      .setInitialDelay(1, TimeUnit.HOURS)
      .build()
    workManager.enqueueUniqueWork(name, ExistingWorkPolicy.REPLACE, existing).result.get()
    entryPoint.embeddingScheduler().embedPending()
    assertEquals(WorkInfo.State.SUCCEEDED, awaitFinished(EmbeddingWorkNames.BACKLOG).state)
    val infos = workManager.getWorkInfosForUniqueWork(name).get()
    assertEquals(listOf(existing.id), infos.map { it.id })
    assertEquals(WorkInfo.State.ENQUEUED, infos.single().state)
    assertEquals(IndexState.CHUNKED, notesRepository().get(planted.note.id)?.indexState)
  }

  @Test
  fun productionProviderWritesFamilyRowsAndPinnedVersionMarkersWithoutLoadingAModel() = runBlocking {
    val planted = seedChunkedNote()
    val pin = entryPoint.pinnedModelPacks().single { it.role == ModelPackRole.EMBEDDING }
    assertNotEquals(EMBEDDING_MODEL_ID, pin.version)
    val fakeEmbedder = object : TextEmbedder {
      override suspend fun embed(input: EmbeddingInput): FloatArray =
        FloatArray(EMBEDDING_DIMENSIONS) { 1.0f }
    }
    val useCase = EmbeddingModule.provideEmbedNoteUseCase(
      notesRepository(), entryPoint.chunkRepository(), entryPoint.embeddingRepository(),
      entryPoint.indexManifestRepository(), fakeEmbedder, entryPoint.pinnedModelPacks(),
    )

    assertEquals(EmbedOutcome.INDEXED, useCase(planted.note.id).outcome)

    assertNotNull(entryPoint.embeddingRepository().getByChunkAndModel(planted.chunkIds.single(), EMBEDDING_MODEL_ID))
    assertNull(entryPoint.embeddingRepository().getByChunkAndModel(planted.chunkIds.single(), pin.version))
    assertEquals(pin.version, entryPoint.indexManifestRepository().get()!!.embeddingModelId)
  }

  private suspend fun awaitFinished(name: String, timeoutMillis: Long = 90_000): WorkInfo {
    val deadline = System.currentTimeMillis() + timeoutMillis
    while (System.currentTimeMillis() < deadline) {
      val info = workManager.getWorkInfosForUniqueWork(name).get().firstOrNull()
      if (info != null && info.state.isFinished) return info
      delay(POLL_MILLIS)
    }
    fail("Work $name did not reach a finished state within $timeoutMillis ms")
    error("unreachable")
  }

  private fun cancelAllWork() {
    workManager.cancelAllWork().result.get()
  }

  private suspend fun seedChunkedNote(chunkCount: Int = 1): PlantedNote {
    val note =
      notesRepository()
        .create(
          Note(
            title = "Scheduling note",
            bodyMarkdown = "The launch review is on Friday and needs two demos.",
            origin = NoteOrigin.USER,
            createdAt = 1_000,
            updatedAt = 1_000,
            indexState = IndexState.CHUNKED,
          ),
        )
    val chunks =
      (0 until chunkCount).map { ordinal ->
        Chunk(
          noteId = note.id,
          ordinal = ordinal,
          text = "chunk $ordinal text",
          startOffset = ordinal * 10,
          endOffset = ordinal * 10 + "chunk $ordinal text".length,
          contentHash = "hash-$ordinal",
          indexVersion = 1,
        )
      }
    val written = entryPoint.chunkRepository().replaceForNote(note.id, chunks)
    return PlantedNote(note = note, chunkIds = written.map { it.id })
  }

  private data class PlantedNote(val note: Note, val chunkIds: List<Long>)

  private companion object {
    const val MODEL_ID = "embeddinggemma-300m"
    const val POLL_MILLIS = 250L
  }
}
