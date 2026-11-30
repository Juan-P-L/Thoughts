package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Opt-in end-to-end check of the pinned official artifacts (Gemma 4 E2B IT from the immutable
 * Hugging Face revision and the EmbeddingGemma task from the versioned MediaPipe path).
 *
 * This is the only JVM test allowed to open a socket. It is skipped before any temporary directory,
 * file store, HTTP client, or network work unless `THOUGHTS_MODEL_REAL_DOWNLOAD=1`, so the default
 * `:app:testDebugUnitTest` run never downloads a model. The full run downloads about 2.77 GB and
 * needs roughly 3 GB free plus enough time to transfer and hash both files.
 */
class RealModelPackDownloadTest {

  @Test
  fun downloadsAndVerifiesBothHostedProductionPacks() = runBlocking {
    assumeTrue(
      "Set THOUGHTS_MODEL_REAL_DOWNLOAD=1 to download and verify the hosted model packs.",
      System.getenv("THOUGHTS_MODEL_REAL_DOWNLOAD") == "1",
    )

    val tempDir = Files.createTempDirectory("thoughts-real-model-download").toFile()
    val fileStore = FileModelPackFileStore(tempDir)
    val repository = FakeModelPackRepository()
    val downloader = ModelPackDownloader(
      manifest = PinnedModelPacks.PRODUCTION,
      httpClient = HttpUrlConnectionModelPackHttpClient(),
      fileStore = fileStore,
      repository = repository,
      clock = { System.currentTimeMillis() },
      retryPolicy = RetryPolicy(),
    )

    val events = mutableListOf<ModelPackDownloadStatus>()
    val scope = CoroutineScope(Dispatchers.Unconfined)
    val collector: Job = scope.launch(start = CoroutineStart.UNDISPATCHED) {
      downloader.events.collect { events += it }
    }

    try {
      listOf(ModelPackRole.LLM, ModelPackRole.EMBEDDING).forEach { role ->
        val pinned = PinnedModelPacks.PRODUCTION.single { it.role == role }
        val eventStart = events.size

        val result = downloader.download(role)

        val progress = events
          .drop(eventStart)
          .filterIsInstance<ModelPackDownloadStatus.Downloading>()
          .filter { it.role == role }

        assertTrue("Expected Installed for $role but was $result", result is ModelPackDownloadStatus.Installed)
        val installed = result as ModelPackDownloadStatus.Installed
        assertEquals(ModelPackState.INSTALLED, installed.pack.state)
        assertNotNull(installed.pack.installedAt)
        assertEquals(ModelPackState.INSTALLED, repository.getByRole(role)?.state)

        assertTrue("Expected progress events for $role", progress.isNotEmpty())
        assertTrue(
          "Progress for $role must not go backwards",
          progress.zipWithNext().all { (previous, next) -> next.bytesDownloaded >= previous.bytesDownloaded },
        )
        assertTrue(progress.all { it.totalBytes == pinned.sizeBytes })
        assertEquals(pinned.sizeBytes, progress.last().bytesDownloaded)

        val finalFile = File(tempDir, pinned.fileName)
        val partialFile = File(tempDir, "${pinned.fileName}.part")
        assertTrue("Missing final file ${finalFile.name}", finalFile.isFile)
        assertFalse("Partial file left behind for $role", partialFile.exists())
        assertEquals(pinned.sizeBytes, finalFile.length())

        val sha256 = fileStore.sha256OfFinal(pinned.fileName)
        assertEquals("SHA-256 mismatch for $role", pinned.sha256, sha256)

        val attempts = progress.map { it.attempt }.distinct()
        println(
          "REAL_DOWNLOAD role=$role bytes=${finalFile.length()} sha256=$sha256 " +
            "progressEvents=${progress.size} first=${progress.first().bytesDownloaded} " +
            "last=${progress.last().bytesDownloaded} attempts=$attempts " +
            "state=${installed.pack.state}",
        )
      }
    } finally {
      collector.cancel()
      scope.cancel()
      tempDir.deleteRecursively()
    }
  }
}
