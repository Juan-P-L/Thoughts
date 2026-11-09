package com.thoughts.app.data

import com.thoughts.app.ai.download.FakeModelPackHttpClient
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.download.ModelPackDownloader
import com.thoughts.app.ai.download.RetryPolicy
import com.thoughts.app.ai.download.modelPackResponse
import com.thoughts.app.ai.download.sha256Hex
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.ModelPackRepository
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ModelPackDownloadPersistenceTest : ObjectBoxTestBase() {
  private lateinit var modelsDirectory: File
  private val content = ByteArray(96) { index -> ('a'.code + index % 26).toByte() }

  @Before
  fun setUpFiles() {
    modelsDirectory = Files.createTempDirectory("model-pack-persistence").toFile()
  }

  @After
  fun tearDownFiles() {
    modelsDirectory.deleteRecursively()
  }

  @Test
  fun realRepositoryRowGoesDownloadingVerifyingInstalled() = runTest {
    val pinned = pinned(data = content)
    val http = FakeModelPackHttpClient { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val recording = RecordingModelPackRepository(modelPackRepository())
    val downloader = downloader(pinned, http, recording)

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Installed)
    assertEquals(
      listOf(ModelPackState.DOWNLOADING, ModelPackState.VERIFYING, ModelPackState.INSTALLED),
      recording.states,
    )
    val row = recording.getByRole(ModelPackRole.LLM)!!
    assertEquals(ModelPackState.INSTALLED, row.state)
    assertEquals(42_000L, row.installedAt)
    assertEquals(content.size.toLong(), row.sizeBytes)
    assertTrue(File(modelsDirectory, pinned.fileName).exists())
  }

  @Test
  fun corruptRunWritesCorruptAndRemovesThePartial() = runTest {
    val pinned = pinned(data = content, sha256 = sha256Hex(ByteArray(8) { 3 }))
    val http = FakeModelPackHttpClient { _, _ -> modelPackResponse(200, content, chunkSize = 16) }
    val recording = RecordingModelPackRepository(modelPackRepository())
    val downloader = downloader(pinned, http, recording)

    val result = downloader.download(ModelPackRole.LLM)

    assertTrue(result is ModelPackDownloadStatus.Corrupt)
    assertEquals(
      listOf(ModelPackState.DOWNLOADING, ModelPackState.VERIFYING, ModelPackState.CORRUPT),
      recording.states,
    )
    val row = recording.getByRole(ModelPackRole.LLM)!!
    assertEquals(ModelPackState.CORRUPT, row.state)
    assertNull(row.installedAt)
    assertFalse(File(modelsDirectory, pinned.fileName).exists())
    assertFalse(File(modelsDirectory, "${pinned.fileName}.part").exists())
  }

  private fun downloader(
    pinned: PinnedModelPack,
    http: FakeModelPackHttpClient,
    repository: ModelPackRepository,
  ): ModelPackDownloader = ModelPackDownloader(
    manifest = listOf(pinned),
    httpClient = http,
    fileStore = FileModelPackFileStore(modelsDirectory),
    repository = repository,
    clock = { 42_000L },
    retryPolicy = RetryPolicy(maxAttempts = 3, initialBackoffMillis = 0, multiplier = 2.0, maxBackoffMillis = 0),
  )

  private fun pinned(
    data: ByteArray,
    sha256: String = sha256Hex(data),
  ): PinnedModelPack = PinnedModelPack(
    role = ModelPackRole.LLM,
    runtime = ModelPackRuntime.LITERT_LM,
    format = ModelPackFormat.LITERTLM,
    version = "1",
    fileName = "model.litertlm",
    sizeBytes = data.size.toLong(),
    sha256 = sha256,
    sourceUrl = "https://models.example.test/model.litertlm",
    license = "test",
  )

  private class RecordingModelPackRepository(
    private val delegate: ModelPackRepository,
  ) : ModelPackRepository by delegate {
    val states = mutableListOf<ModelPackState>()

    override suspend fun upsert(pack: ModelPack): ModelPack =
      delegate.upsert(pack).also { states += it.state }
  }
}
