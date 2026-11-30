package com.thoughts.app.ai.setup

import com.thoughts.app.ai.download.FakeModelPackHttpClient
import com.thoughts.app.ai.download.FakeModelPackRepository
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.download.ModelPackDownloader
import com.thoughts.app.ai.download.RetryPolicy
import com.thoughts.app.ai.download.modelPackResponse
import com.thoughts.app.ai.download.sha256Hex
import com.thoughts.app.domain.download.ModelPackHttpResponse
import com.thoughts.app.domain.index.EmbeddingScheduler
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.toModelPack
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelSetupCoordinatorTest {

  private lateinit var directory: File
  private val http = FakeModelPackHttpClient()
  private val repository = FakeModelPackRepository()
  private val embeddingScheduler = RecordingEmbeddingScheduler()

  private val llmContent = "language-model-bytes".encodeToByteArray()
  private val embeddingContent = "embedding-model-bytes".encodeToByteArray()

  private val pinned =
    listOf(
      pinned(ModelPackRole.LLM, "gemma.litertlm", llmContent),
      pinned(ModelPackRole.EMBEDDING, "embedding.tflite", embeddingContent),
    )

  @Before
  fun setUp() {
    directory = Files.createTempDirectory("model-setup-coordinator").toFile()
    http.responder = { request, _ ->
      when (request.url) {
        pinned[0].sourceUrl -> modelPackResponse(200, llmContent)
        pinned[1].sourceUrl -> modelPackResponse(200, embeddingContent)
        else -> error("Unexpected request: ${request.url}")
      }
    }
  }

  @After
  fun tearDown() {
    directory.deleteRecursively()
  }

  @Test
  fun downloadsTheLanguagePackFirstThenTheEmbeddingPack() = runTest {
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    advanceUntilIdle()

    assertEquals(2, http.requests.size)
    assertEquals(pinned[0].sourceUrl, http.requests[0].url)
    assertEquals(pinned[1].sourceUrl, http.requests[1].url)
    assertEquals(ModelPackState.INSTALLED, repository.getByRole(ModelPackRole.LLM)?.state)
    assertEquals(ModelPackState.INSTALLED, repository.getByRole(ModelPackRole.EMBEDDING)?.state)
    assertFalse(coordinator.sessionActive.value)
    assertTrue(coordinator.status.value is ModelPackDownloadStatus.Installed)
    assertEquals("A successful setup drains the embedding backlog once", 1, embeddingScheduler.pendingCalls)
  }

  @Test
  fun anAlreadyInstalledEmbeddingPackAlsoDrainsTheBacklog() = runTest {
    pinned.forEach { pack ->
      File(directory, pack.fileName).writeBytes(
        if (pack.role == ModelPackRole.LLM) llmContent else embeddingContent,
      )
      repository.upsert(pack.toModelPack(ModelPackState.INSTALLED, installedAt = 500))
    }
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    advanceUntilIdle()

    assertTrue(http.requests.isEmpty())
    assertTrue(coordinator.status.value is ModelPackDownloadStatus.AlreadyInstalled)
    assertEquals(1, embeddingScheduler.pendingCalls)
    assertFalse(coordinator.sessionActive.value)
  }

  @Test
  fun aFailedEmbeddingDownloadDoesNotDrainTheBacklog() = runTest {
    http.responder = { request, _ ->
      if (request.url == pinned[0].sourceUrl) {
        modelPackResponse(200, llmContent)
      } else {
        ModelPackHttpResponse(statusCode = 404, contentLength = 0, body = flow {})
      }
    }
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    advanceUntilIdle()

    assertEquals(ModelPackState.INSTALLED, repository.getByRole(ModelPackRole.LLM)?.state)
    assertEquals(ModelPackState.FAILED, repository.getByRole(ModelPackRole.EMBEDDING)?.state)
    assertEquals(0, embeddingScheduler.pendingCalls)
  }

  @Test
  fun skipsTheEmbeddingPackWhenTheLanguagePackFails() = runTest {
    http.responder = { _, _ -> ModelPackHttpResponse(statusCode = 404, contentLength = 0, body = flow {}) }
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    advanceUntilIdle()

    assertEquals(1, http.requests.size)
    assertEquals(pinned[0].sourceUrl, http.requests[0].url)
    assertEquals(ModelPackState.FAILED, repository.getByRole(ModelPackRole.LLM)?.state)
    assertTrue(repository.getByRole(ModelPackRole.EMBEDDING) == null)
    assertFalse(coordinator.sessionActive.value)
  }

  @Test
  fun aSecondDownloadTapWhileTheSessionIsActiveIsIgnored() = runTest {
    val gate = CompletableDeferred<Unit>()
    http.responder = { request, _ ->
      gate.await()
      when (request.url) {
        pinned[0].sourceUrl -> modelPackResponse(200, llmContent)
        else -> modelPackResponse(200, embeddingContent)
      }
    }
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    runCurrent()
    assertTrue(coordinator.sessionActive.value)

    coordinator.downloadAll()
    runCurrent()
    assertEquals(1, http.requests.size)

    gate.complete(Unit)
    advanceUntilIdle()
    assertFalse(coordinator.sessionActive.value)
  }

  @Test
  fun cancelStopsTheJobAndKeepsThePartialFile() = runTest {
    val prefix = llmContent.copyOfRange(0, 6)
    http.responder = { _, _ ->
      ModelPackHttpResponse(
        statusCode = 200,
        totalBytes = llmContent.size.toLong(),
        rangeStart = null,
        contentLength = llmContent.size.toLong(),
        body =
          flow {
            emit(prefix)
            awaitCancellation()
          },
      )
    }
    val coordinator = coordinator(this)

    coordinator.downloadAll()
    runCurrent()
    coordinator.cancel()
    advanceUntilIdle()

    assertFalse(coordinator.sessionActive.value)
    assertEquals(ModelPackState.ABSENT, repository.getByRole(ModelPackRole.LLM)?.state)
    assertTrue(repository.upserts.any { it.state == ModelPackState.ABSENT })
    assertEquals(1, http.requests.size)
    assertEquals(prefix.size.toLong(), File(directory, "${pinned[0].fileName}.part").length())
  }

  private fun coordinator(scope: CoroutineScope): ModelSetupCoordinator =
    ModelSetupCoordinator(downloader(), embeddingScheduler, scope)

  private fun downloader(): ModelPackDownloader =
    ModelPackDownloader(
      manifest = pinned,
      httpClient = http,
      fileStore = FileModelPackFileStore(directory),
      repository = repository,
      clock = { 5_000L },
      retryPolicy = RetryPolicy(maxAttempts = 1, initialBackoffMillis = 0, maxBackoffMillis = 0),
    )

  private fun pinned(role: ModelPackRole, fileName: String, content: ByteArray): PinnedModelPack =
    PinnedModelPack(
      role = role,
      runtime = if (role == ModelPackRole.LLM) ModelPackRuntime.LITERT_LM else ModelPackRuntime.MEDIAPIPE_TEXT,
      format = if (role == ModelPackRole.LLM) ModelPackFormat.LITERTLM else ModelPackFormat.TFLITE,
      version = "test-${role.name.lowercase()}",
      fileName = fileName,
      sizeBytes = content.size.toLong(),
      sha256 = sha256Hex(content),
      sourceUrl = "https://example.test/$fileName",
      license = "Gemma Terms of Use",
    )

  /** Counts scheduling calls so the install trigger is observable without WorkManager. */
  private class RecordingEmbeddingScheduler : EmbeddingScheduler {
    var pendingCalls: Int = 0
      private set
    val noteCalls = mutableListOf<Long>()

    override fun embedNote(noteId: Long) {
      noteCalls.add(noteId)
    }

    override fun embedPending() {
      pendingCalls += 1
    }
  }
}
