package com.thoughts.app.ai.download

import com.thoughts.app.domain.download.ModelPackHttpResponse
import com.thoughts.app.domain.model.ModelPackDownloadFailure
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.toModelPack
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ModelPackDownloaderTest {
  private lateinit var directory: File
  private val http = FakeModelPackHttpClient()
  private val repository = FakeModelPackRepository()

  private val content = ByteArray(128) { index -> ('a'.code + index % 26).toByte() }

  @Before
  fun setUp() {
    directory = Files.createTempDirectory("model-pack-downloader").toFile()
  }

  @After
  fun tearDown() {
    directory.deleteRecursively()
  }

  @Test
  fun freshDownloadReportsProgressAndInstalls() = runTest {
    http.responder = { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val downloader = downloader()
    val recorder = recordEvents(downloader)
    try {
      val result = downloader.download(ModelPackRole.LLM)

      assertTrue(result is ModelPackDownloadStatus.Installed)
      val installed = result as ModelPackDownloadStatus.Installed
      assertEquals(ModelPackState.INSTALLED, installed.pack.state)
      assertEquals(5_000L, installed.pack.installedAt)
      assertEquals(result, downloader.status.value)
      assertEquals(1, http.requests.size)
      assertNull(http.requests.single().rangeStart)
      assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
      assertFalse(partialFile("model.bin").exists())

      val progress = recorder.values.filterIsInstance<ModelPackDownloadStatus.Downloading>()
      assertTrue(progress.size > 1)
      assertEquals(0L, progress.first().resumedFromBytes)
      assertTrue(progress.all { it.resumedFromBytes == 0L && it.attempt == 1 })
      assertTrue(progress.zipWithNext().all { (previous, next) -> next.bytesDownloaded >= previous.bytesDownloaded })
      assertEquals(content.size.toLong(), progress.last().bytesDownloaded)
      assertTrue(recorder.values.any { it is ModelPackDownloadStatus.Verifying })
      assertTrue(recorder.values.last() is ModelPackDownloadStatus.Installed)
      assertEquals(
        listOf(ModelPackState.DOWNLOADING, ModelPackState.VERIFYING, ModelPackState.INSTALLED),
        repository.upserts.map { it.state },
      )
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun resumeUsesRangeAndReportsResumedBytes() = runTest {
    val partialBytes = 48L
    partialFile("model.bin").writeBytes(content.copyOfRange(0, partialBytes.toInt()))
    http.responder = { request, _ ->
      assertEquals(partialBytes, request.rangeStart)
      rangedResponse(
        content = content.copyOfRange(partialBytes.toInt(), content.size),
        rangeStart = partialBytes,
        totalBytes = content.size.toLong(),
        chunkSize = 8,
      )
    }
    val downloader = downloader()
    val recorder = recordEvents(downloader)
    try {
      val result = downloader.download(ModelPackRole.LLM)

      assertTrue(result is ModelPackDownloadStatus.Installed)
      assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
      assertEquals(1, http.requests.size)
      val progress = recorder.values.filterIsInstance<ModelPackDownloadStatus.Downloading>()
      assertTrue(progress.isNotEmpty())
      assertTrue(progress.all { it.resumedFromBytes == partialBytes })
      assertEquals(content.size.toLong(), progress.last().bytesDownloaded)
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun serverIgnoringRangeTruncatesAndRewrites() = runTest {
    val staleBytes = 20
    partialFile("model.bin").writeBytes(ByteArray(staleBytes) { 7 })
    http.responder = { request, _ ->
      assertEquals(staleBytes.toLong(), request.rangeStart)
      modelPackResponse(200, content, chunkSize = 16)
    }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Installed)
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
    assertEquals(content.size.toLong(), finalFile("model.bin").length())
    assertEquals(1, http.requests.size)
  }

  @Test
  fun checksumMismatchIsCorruptDeletesPartialAndRestartsFromZero() = runTest {
    val manifest = mutableListOf(pinned(data = content, sha256 = sha256Hex(ByteArray(16) { 9 })))
    http.responder = { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val downloader = downloader(manifest = manifest)

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Corrupt)
    assertEquals(ModelPackDownloadFailure.ChecksumMismatch, (result as ModelPackDownloadStatus.Corrupt).reason)
    assertFalse(finalFile("model.bin").exists())
    assertFalse(partialFile("model.bin").exists())
    assertEquals(ModelPackState.CORRUPT, repository.getByRole(ModelPackRole.LLM)?.state)
    assertNull(repository.getByRole(ModelPackRole.LLM)?.installedAt)

    manifest[0] = pinned(data = content)
    http.responder = { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val retry = downloader.download(ModelPackRole.LLM)

    assertTrue(retry is ModelPackDownloadStatus.Installed)
    assertEquals(2, http.requests.size)
    assertNull(http.requests[1].rangeStart)
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
  }

  @Test
  fun overshootIsCorrupt() = runTest {
    val oversized = ByteArray(content.size + 16) { index -> content[index % content.size] }
    http.responder = { _, _ ->
      modelPackResponse(200, oversized, totalBytes = null, contentLength = content.size.toLong(), chunkSize = 16)
    }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Corrupt)
    assertEquals(ModelPackDownloadFailure.SizeMismatch, (result as ModelPackDownloadStatus.Corrupt).reason)
    assertFalse(finalFile("model.bin").exists())
    assertFalse(partialFile("model.bin").exists())
    assertEquals(ModelPackState.CORRUPT, repository.getByRole(ModelPackRole.LLM)?.state)
  }

  @Test
  fun serverTotalDisagreementIsCorrupt() = runTest {
    http.responder = { _, _ ->
      modelPackResponse(200, content, contentLength = content.size + 1L)
    }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Corrupt)
    assertEquals(ModelPackDownloadFailure.SizeMismatch, (result as ModelPackDownloadStatus.Corrupt).reason)
    assertFalse(finalFile("model.bin").exists())
    assertFalse(partialFile("model.bin").exists())
  }

  @Test
  fun transientFailuresRetryThenSucceed() = runTest {
    http.responder = { _, index ->
      when (index) {
        0 -> throw IOException("connection reset")
        1 -> modelPackResponse(503, ByteArray(0), totalBytes = null, contentLength = null)
        else -> modelPackResponse(200, content, chunkSize = 16)
      }
    }
    val downloader = downloader()
    val recorder = recordEvents(downloader)
    try {
      val result = downloader.download(ModelPackRole.LLM)

      assertTrue(result is ModelPackDownloadStatus.Installed)
      assertEquals(3, http.requests.size)
      val retrying = recorder.values.filterIsInstance<ModelPackDownloadStatus.Retrying>()
      assertEquals(listOf(2, 3), retrying.map { it.attempt })
      assertTrue(retrying.all { it.maxAttempts == 3 })
      assertEquals(ModelPackDownloadFailure.Network, retrying[0].reason)
      assertEquals(ModelPackDownloadFailure.Http(503), retrying[1].reason)
      assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun retryExhaustionKeepsPartialAndFails() = runTest {
    http.responder = { request, _ ->
      val start = request.rangeStart ?: 0L
      val prefix = content.copyOfRange(start.toInt(), (start + 16).toInt())
      if (start == 0L) {
        ModelPackHttpResponse(
          statusCode = 200,
          totalBytes = content.size.toLong(),
          contentLength = content.size.toLong(),
          body = failingBody(prefix, IOException("dropped")),
        )
      } else {
        ModelPackHttpResponse(
          statusCode = 206,
          totalBytes = content.size.toLong(),
          rangeStart = start,
          contentLength = content.size - start,
          body = failingBody(prefix, IOException("dropped")),
        )
      }
    }
    val downloader = downloader()
    val recorder = recordEvents(downloader)
    try {
      val result = downloader.download(ModelPackRole.LLM)

      assertTrue(result is ModelPackDownloadStatus.Failed)
      val failed = result as ModelPackDownloadStatus.Failed
      assertEquals(ModelPackDownloadFailure.Network, failed.reason)
      assertEquals(3, http.requests.size)
      assertEquals(listOf(null, 16L, 32L), http.requests.map { it.rangeStart })
      assertEquals(48L, failed.partialBytes)
      assertEquals(48L, partialFile("model.bin").length())
      assertFalse(finalFile("model.bin").exists())
      assertEquals(ModelPackState.FAILED, repository.getByRole(ModelPackRole.LLM)?.state)
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun truncatedBodyRetriesAndResumesThenFails() = runTest {
    http.responder = { request, _ ->
      val start = request.rangeStart ?: 0L
      val prefix = content.copyOfRange(start.toInt(), (start + 16).toInt())
      if (start == 0L) {
        ModelPackHttpResponse(
          statusCode = 200,
          totalBytes = content.size.toLong(),
          contentLength = content.size.toLong(),
          body = completingBody(prefix),
        )
      } else {
        ModelPackHttpResponse(
          statusCode = 206,
          totalBytes = content.size.toLong(),
          rangeStart = start,
          contentLength = content.size - start,
          body = completingBody(prefix),
        )
      }
    }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Failed)
    assertEquals(ModelPackDownloadFailure.TruncatedBody, (result as ModelPackDownloadStatus.Failed).reason)
    assertEquals(3, http.requests.size)
    assertEquals(48L, partialFile("model.bin").length())
    assertFalse(finalFile("model.bin").exists())
  }

  @Test
  fun storagePreflightBlocksBeforeNetworkAndWritesNothing() = runTest {
    val fileStore = SpaceLimitedFileStore(FileModelPackFileStore(directory), available = 0L)
    http.responder = { _, _ -> error("network must not be used") }
    val downloader = downloader(fileStore = fileStore)
    val recorder = recordEvents(downloader)
    try {
      val result = downloader.download(ModelPackRole.LLM)

      assertTrue(result is ModelPackDownloadStatus.BlockedInsufficientStorage)
      val blocked = result as ModelPackDownloadStatus.BlockedInsufficientStorage
      assertEquals(content.size.toLong() + ModelPackDownloader.SAFETY_MARGIN_BYTES, blocked.requiredBytes)
      assertEquals(0L, blocked.availableBytes)
      assertTrue(http.requests.isEmpty())
      assertTrue(repository.upserts.isEmpty())
      assertFalse(finalFile("model.bin").exists())
      assertFalse(partialFile("model.bin").exists())
      assertTrue(recorder.values.last() is ModelPackDownloadStatus.BlockedInsufficientStorage)
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun completePartialVerifiesWithZeroExtraSpace() = runTest {
    partialFile("model.bin").writeBytes(content)
    val fileStore = SpaceLimitedFileStore(FileModelPackFileStore(directory), available = 0L)
    val downloader = downloader(fileStore = fileStore)

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Installed)
    assertTrue(http.requests.isEmpty())
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
    assertFalse(partialFile("model.bin").exists())
  }

  @Test
  fun cancellationKeepsResumablePartialAndRethrows() = runTest {
    http.responder = { _, _ ->
      ModelPackHttpResponse(
        statusCode = 200,
        totalBytes = content.size.toLong(),
        contentLength = content.size.toLong(),
        body = flow {
          emit(content.copyOfRange(0, 20))
          awaitCancellation()
        },
      )
    }
    val downloader = downloader()
    val recorder = recordEvents(downloader)
    try {
      val job = launch { downloader.download(ModelPackRole.LLM) }
      advanceUntilIdle()

      val partialBytes = partialFile("model.bin").length()
      assertTrue(partialBytes > 0)
      job.cancel()
      job.join()

      assertTrue(job.isCancelled)
      val cancelled = recorder.values.filterIsInstance<ModelPackDownloadStatus.Cancelled>().single()
      assertEquals(partialBytes, cancelled.partialBytes)
      assertTrue(partialFile("model.bin").exists())
      assertEquals(ModelPackState.ABSENT, repository.getByRole(ModelPackRole.LLM)?.state)
      assertFalse(finalFile("model.bin").exists())

      http.responder = { request, _ ->
        assertEquals(partialBytes, request.rangeStart)
        rangedResponse(
          content = content.copyOfRange(partialBytes.toInt(), content.size),
          rangeStart = partialBytes,
          totalBytes = content.size.toLong(),
        )
      }
      val resumed = downloader.download(ModelPackRole.LLM)

      assertTrue(resumed is ModelPackDownloadStatus.Installed)
      assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
    } finally {
      recorder.stop()
    }
  }

  @Test
  fun unconfiguredOrInvalidManifestFailsClosed() = runTest {
    val invalidEntries = listOf(
      pinned(data = content, sourceUrl = "", sha256 = "", sizeBytes = 0),
      pinned(data = content, sha256 = ""),
      pinned(data = content, sourceUrl = "http://models.example.test/model.bin"),
      pinned(data = content, sha256 = "not-a-sha"),
      pinned(data = content, sizeBytes = 0),
      pinned(data = content, fileName = "../escape.bin"),
      pinned(data = content, version = ""),
    )
    http.responder = { _, _ -> error("network must not be used") }

    for (entry in invalidEntries) {
      if (entry.role == ModelPackRole.LLM) http.requests.clear()
      val downloader = downloader(manifest = listOf(entry))
      val result = downloader.download(ModelPackRole.LLM)

      assertEquals(ModelPackDownloadStatus.NotConfigured(ModelPackRole.LLM), result)
      assertTrue(http.requests.isEmpty())
      assertTrue(repository.upserts.isEmpty())
      assertFalse(finalFile("model.bin").exists())
    }
  }

  @Test
  fun anOldInstalledRowDoesNotBypassHashAdoptionOfTheNewPinnedFile() = runTest {
    val current = pinned(data = content)
    repository.upsert(current.copy(version = "old-raw", fileName = "old.tflite", format = ModelPackFormat.TFLITE)
      .toModelPack(ModelPackState.INSTALLED, installedAt = 1_234L))
    finalFile("model.bin").writeBytes(content)

    val result = downloader().download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.AlreadyInstalled)
    val adopted = (result as ModelPackDownloadStatus.AlreadyInstalled).pack
    assertEquals(current.version, adopted.version)
    assertEquals(current.fileName, adopted.fileName)
    assertEquals(current.format, adopted.format)
    assertTrue(http.requests.isEmpty())
  }

  @Test
  fun alreadyInstalledIsNotRedownloaded() = runTest {
    finalFile("model.bin").writeBytes(content)
    repository.upsert(pinned(data = content).toModelPack(ModelPackState.INSTALLED, installedAt = 1_234L))
    http.responder = { _, _ -> error("network must not be used") }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.AlreadyInstalled)
    assertEquals(1_234L, (result as ModelPackDownloadStatus.AlreadyInstalled).pack.installedAt)
    assertTrue(http.requests.isEmpty())
  }

  @Test
  fun unverifiedLeftoverFinalIsAdoptedOnlyOnMatch() = runTest {
    finalFile("model.bin").writeBytes(content)
    http.responder = { _, _ -> error("network must not be used") }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.AlreadyInstalled)
    assertTrue(http.requests.isEmpty())
    val row = repository.getByRole(ModelPackRole.LLM)!!
    assertEquals(ModelPackState.INSTALLED, row.state)
    assertEquals(5_000L, row.installedAt)
  }

  @Test
  fun mismatchedLeftoverFinalIsDeletedAndDownloadedAgain() = runTest {
    finalFile("model.bin").writeBytes(ByteArray(content.size) { 0 })
    http.responder = { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Installed)
    assertEquals(1, http.requests.size)
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
  }

  @Test
  fun missingOrSizeMismatchedFinalIsDowngraded() = runTest {
    repository.upsert(pinned(data = content).toModelPack(ModelPackState.INSTALLED, installedAt = 1_000L))
    http.responder = { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val downloader = downloader()

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Installed)
    assertEquals(1, http.requests.size)
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())

    finalFile("model.bin").writeBytes(ByteArray(3))
    repository.upsert(pinned(data = content).toModelPack(ModelPackState.INSTALLED, installedAt = 1_000L))
    val mismatch = downloader.download(ModelPackRole.LLM)

    assertTrue(mismatch is ModelPackDownloadStatus.Installed)
    assertEquals(2, http.requests.size)
    assertEquals(content.toList(), finalFile("model.bin").readBytes().toList())
  }

  @Test
  fun verifyInstalledRehashesWithoutNetwork() = runTest {
    finalFile("model.bin").writeBytes(content)
    repository.upsert(pinned(data = content).toModelPack(ModelPackState.INSTALLED, installedAt = 777L))
    http.responder = { _, _ -> error("network must not be used") }
    val downloader = downloader()

    val valid = downloader.verifyInstalled(ModelPackRole.LLM)

    assertTrue(valid is ModelPackDownloadStatus.Installed)
    assertEquals(777L, repository.getByRole(ModelPackRole.LLM)?.installedAt)
    assertTrue(http.requests.isEmpty())

    finalFile("model.bin").writeBytes(ByteArray(content.size) { 1 })
    val corrupt = downloader.verifyInstalled(ModelPackRole.LLM)

    assertTrue(corrupt is ModelPackDownloadStatus.Corrupt)
    assertEquals(ModelPackDownloadFailure.ChecksumMismatch, (corrupt as ModelPackDownloadStatus.Corrupt).reason)
    assertFalse(finalFile("model.bin").exists())
    assertEquals(ModelPackState.CORRUPT, repository.getByRole(ModelPackRole.LLM)?.state)
  }

  @Test fun missingInstalledFileThenExplicitRedownloadRecovers() = runTest {
    repository.upsert(pinned(data = content).toModelPack(ModelPackState.INSTALLED, 1))
    val engine = downloader()
    assertTrue(engine.verifyInstalled(ModelPackRole.LLM) is ModelPackDownloadStatus.Corrupt)
    assertTrue(http.requests.isEmpty())
    http.responder = { _, _ -> modelPackResponse(200, content) }
    assertTrue(engine.download(ModelPackRole.LLM) is ModelPackDownloadStatus.Installed)
  }

  @Test fun storageInstallFailureThenRetryRecoversAndSecondaryPersistenceFailureIsContained() = runTest {
    var failInstall = true
    val disk = FileModelPackFileStore(directory)
    val faulty = object : ModelPackFileStore by disk {
      override fun install(fileName: String) {
        if (failInstall) throw IOException("ENOSPC")
        disk.install(fileName)
      }
    }
    http.responder = { _, _ -> modelPackResponse(200, content) }
    val engine = downloader(fileStore=faulty)
    assertTrue(engine.download(ModelPackRole.LLM) is ModelPackDownloadStatus.Failed)
    assertFalse(finalFile("model.bin").exists())
    failInstall = false
    assertTrue(engine.download(ModelPackRole.LLM) is ModelPackDownloadStatus.Installed)
    val brokenRepo = object : com.thoughts.app.domain.repository.ModelPackRepository by repository {
      override suspend fun upsert(pack: com.thoughts.app.domain.model.ModelPack): com.thoughts.app.domain.model.ModelPack = throw IOException("ENOSPC")
    }
    finalFile("model.bin").delete()
    val broken = ModelPackDownloader(listOf(pinned(data=content)), http, disk, brokenRepo, { 1 }, ZERO_RETRY)
    assertTrue(broken.download(ModelPackRole.LLM) is ModelPackDownloadStatus.Failed)
  }
  private fun downloader(
    manifest: List<PinnedModelPack> = listOf(pinned(data = content)),
    fileStore: ModelPackFileStore = FileModelPackFileStore(directory),
    retryPolicy: RetryPolicy = ZERO_RETRY,
    clock: () -> Long = { 5_000L },
  ): ModelPackDownloader =
    ModelPackDownloader(manifest, http, fileStore, repository, clock, retryPolicy)

  private fun pinned(
    data: ByteArray,
    role: ModelPackRole = ModelPackRole.LLM,
    fileName: String = "model.bin",
    sourceUrl: String = "https://models.example.test/model.bin",
    sha256: String = sha256Hex(data),
    sizeBytes: Long = data.size.toLong(),
    version: String = "1",
  ): PinnedModelPack = PinnedModelPack(
    role = role,
    runtime = ModelPackRuntime.LITERT_LM,
    format = ModelPackFormat.LITERTLM,
    version = version,
    fileName = fileName,
    sizeBytes = sizeBytes,
    sha256 = sha256,
    sourceUrl = sourceUrl,
    license = "test",
  )

  private fun finalFile(fileName: String): File = File(directory, fileName)

  private fun partialFile(fileName: String): File = File(directory, "$fileName.part")

  private fun TestScope.recordEvents(downloader: ModelPackDownloader): EventRecorder {
    val values = mutableListOf<ModelPackDownloadStatus>()
    val job = launch(UnconfinedTestDispatcher(testScheduler)) {
      downloader.events.collect { values += it }
    }
    return EventRecorder(values, job)
  }

  private class EventRecorder(
    val values: List<ModelPackDownloadStatus>,
    private val job: Job,
  ) {
    fun stop() {
      job.cancel()
    }
  }

  private class SpaceLimitedFileStore(
    delegate: ModelPackFileStore,
    private val available: Long,
  ) : ModelPackFileStore by delegate {
    override fun usableSpaceBytes(): Long = available
  }

  private companion object {
    val ZERO_RETRY = RetryPolicy(
      maxAttempts = 3,
      initialBackoffMillis = 0,
      multiplier = 2.0,
      maxBackoffMillis = 0,
    )
  }
}
