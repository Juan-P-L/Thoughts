package com.thoughts.app.ai.embedding

import android.content.Context
import android.util.Log
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder as MediaPipeTextEmbedderTask
import com.thoughts.app.ai.download.ModelPackFileStore
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.embedding.EmbeddingUnavailableException
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.repository.ModelPackRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * MediaPipe Text Embedder adapter for the installed EmbeddingGemma 300M pack.
 *
 * One application-scoped single-thread executor owns the native [MediaPipeTextEmbedderTask]:
 * creation and every `embed` call run on it, never on the main thread. The embedder is created
 * lazily once per process, only after the installed row is `INSTALLED`, matches the compiled pin on
 * every field, and the on-disk file matches the pinned byte size. A failed load is never cached, so
 * a later install can retry.
 *
 * Options keep `quantize = false` and `l2Normalize = false`: ObjectBox stores plain float vectors and
 * the HNSW index uses cosine distance. Each input is bounded by [EmbeddingInputFormatter] and mapped
 * to the runtime's retrieval format (`RETRIEVAL_DOCUMENT` with the note title, or `RETRIEVAL_QUERY`
 * without one). Only the load latency, the model version and the vector length are logged; note text
 * never reaches the log.
 */
@Singleton
class MediaPipeTextEmbedder
@Inject
constructor(
  @param:ApplicationContext private val context: Context,
  private val modelPacks: ModelPackRepository,
  private val modelFiles: ModelPackFileStore,
  private val pinnedPacks: List<PinnedModelPack>,
  private val formatter: EmbeddingInputFormatter,
) : TextEmbedder {

  private val executor =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "mediapipe-text-embedder").apply { isDaemon = true }
    }
  private val dispatcher = executor.asCoroutineDispatcher()
  private val loadMutex = Mutex()

  @Volatile private var embedder: MediaPipeTextEmbedderTask? = null

  override suspend fun embed(input: EmbeddingInput): FloatArray {
    val loaded = ensureLoaded()
    val formatted = formatter.format(input)
    return withContext(dispatcher) {
      val result =
        try {
          loaded.embed(formatted.text, formatContext(formatted.role, formatted.title))
        } catch (cancelled: CancellationException) {
          throw cancelled
        } catch (error: Exception) {
          throw EmbeddingUnavailableException("The on-device embedder failed", error)
        }
      val embedding =
        result.embeddingResult().embeddings().firstOrNull()
          ?: throw EmbeddingUnavailableException("The embedder returned no vector")
      val vector =
        embedding.floatEmbedding()
          ?: throw EmbeddingUnavailableException("The embedder returned a non-float vector")
      val copy = vector.copyOf()
      if (copy.size != EMBEDDING_DIMENSIONS || copy.any { !it.isFinite() }) {
        throw EmbeddingUnavailableException(
          "The embedder returned an invalid vector of ${copy.size} values",
        )
      }
      copy
    }
  }

  private fun formatContext(
    role: EmbeddingRole,
    title: String?,
  ): MediaPipeTextEmbedderTask.TextFormatContext {
    val builder = MediaPipeTextEmbedderTask.TextFormatContext.builder()
    when (role) {
      EmbeddingRole.DOCUMENT -> {
        builder
          .setTaskType(MediaPipeTextEmbedderTask.EmbeddingType.RETRIEVAL_DOCUMENT)
          .setRole(MediaPipeTextEmbedderTask.TextRole.DOCUMENT)
        if (title != null) builder.setTitle(title)
      }
      EmbeddingRole.QUERY ->
        builder
          .setTaskType(MediaPipeTextEmbedderTask.EmbeddingType.RETRIEVAL_QUERY)
          .setRole(MediaPipeTextEmbedderTask.TextRole.QUERY)
    }
    return builder.build()
  }

  private suspend fun ensureLoaded(): MediaPipeTextEmbedderTask {
    embedder?.let { return it }
    return loadMutex.withLock {
      embedder?.let { return@withLock it }
      val loaded = withContext(dispatcher) { loadEmbedder() }
      embedder = loaded
      loaded
    }
  }

  private suspend fun loadEmbedder(): MediaPipeTextEmbedderTask {
    val pinned =
      pinnedPacks.firstOrNull { it.role == ModelPackRole.EMBEDDING }
        ?: throw EmbeddingUnavailableException("No pinned embedding pack")
    val row =
      try {
        modelPacks.getByRole(ModelPackRole.EMBEDDING)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        throw EmbeddingUnavailableException("Could not read the installed embedding row", error)
      }
    if (row == null || row.state != ModelPackState.INSTALLED) {
      throw EmbeddingUnavailableException("The embedding pack is not installed")
    }
    if (!pinned.matchesInstalled(row)) {
      throw EmbeddingUnavailableException("The installed embedding pack does not match the pin")
    }

    val path = modelFiles.finalPath(pinned.fileName)
    val file = File(path)
    if (!file.isFile) throw EmbeddingUnavailableException("The installed embedding file is missing")
    if (file.length() != pinned.sizeBytes) {
      throw EmbeddingUnavailableException("The installed embedding file size does not match the pin")
    }

    val startedAt = System.nanoTime()
    val loaded =
      try {
        val options =
          MediaPipeTextEmbedderTask.TextEmbedderOptions.builder()
            .setBaseOptions(BaseOptions.builder().setModelAssetPath(path).build())
            .setQuantize(false)
            .setL2Normalize(false)
            .build()
        MediaPipeTextEmbedderTask.createFromOptions(context, options)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        // Never cache or close an embedder whose creation threw.
        throw EmbeddingUnavailableException("The on-device embedder could not start", error)
      }
    val loadMillis = (System.nanoTime() - startedAt) / 1_000_000
    Log.i(
      TAG,
      "embedder_load_ms=$loadMillis model_version=${pinned.version} dimensions=$EMBEDDING_DIMENSIONS",
    )
    return loaded
  }

  private companion object {
    const val TAG = "MediaPipeTextEmbedder"
  }
}
