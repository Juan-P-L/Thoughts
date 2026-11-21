package com.thoughts.app.ai.inference

import android.content.Context
import android.util.Log
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import com.thoughts.app.ai.download.ModelPackFileStore
import com.thoughts.app.domain.inference.LanguageModelRequest
import com.thoughts.app.domain.inference.LlmEngine
import com.thoughts.app.domain.inference.LlmUnavailableException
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * CPU LiteRT-LM adapter for the installed Gemma language pack.
 *
 * One application-scoped single-thread executor owns the [Engine] and every [Conversation].
 * Creation, initialization, streaming, cancellation and closing all run on it. The engine is loaded
 * lazily once per process, only after the installed row matches the pinned model and the file's
 * size matches the pin. A failed load never leaves a partially initialized engine behind.
 *
 * No model bytes are bundled in the APK; the path comes from the download layer. Only the model
 * version and load latency are logged, never note content.
 */
@Singleton
class LiteRtLmEngine
@Inject
constructor(
  @param:ApplicationContext private val context: Context,
  private val modelPacks: ModelPackRepository,
  private val modelFiles: ModelPackFileStore,
  private val pinnedPacks: List<PinnedModelPack>,
) : LlmEngine {

  private val executor =
    Executors.newSingleThreadExecutor { runnable ->
      Thread(runnable, "litert-lm-engine").apply { isDaemon = true }
    }
  private val dispatcher = executor.asCoroutineDispatcher()
  private val loadMutex = Mutex()

  /** Stored only after `initialize()` returns; a failed initialization is never closed. */
  @Volatile private var engine: Engine? = null

  override fun generate(request: LanguageModelRequest): Flow<String> =
    flow {
        val loaded = ensureLoaded()
        val configuration = ConversationConfig(
          systemInstruction = Contents.of(request.systemInstruction),
          samplerConfig = SamplerConfig(topK = 10, topP = 0.95, temperature = request.temperature),
          maxOutputToken = request.maxOutputTokens,
        )
        val conversation: Conversation = withContext(dispatcher) {
          NativeLlmTestObserver.record("createConversation", configuration)
          loaded.createConversation(configuration)
        }
        // A backstop for runtimes that ignore the configured cap; 4 characters ~= 1 token.
        val maxChars = (request.maxOutputTokens * 4).coerceAtLeast(1)
        var emitted = 0
        try {
          NativeLlmTestObserver.record("sendMessageAsync", configuration, request.prompt)
          conversation.sendMessageAsync(request.prompt).collect { message ->
            val text = message.toString()
            if (text.isNotEmpty() && emitted < maxChars) {
              val chunk = text.take(maxChars - emitted)
              emitted += chunk.length
              emit(chunk)
            }
          }
        } finally {
          // Cancelling the collector must stop the native process before the conversation closes.
          withContext(NonCancellable + dispatcher) {
            NativeLlmTestObserver.record("cancelProcess", configuration)
            runCatching { conversation.cancelProcess() }
            runCatching { conversation.close(); NativeLlmTestObserver.record("conversationClosed", configuration) }
          }
        }
      }
      .flowOn(dispatcher)

  private suspend fun ensureLoaded(): Engine {
    engine?.let { return it }
    return loadMutex.withLock {
      engine?.let { return@withLock it }
      val loaded = withContext(dispatcher) { loadEngine() }
      engine = loaded
      loaded
    }
  }

  private suspend fun loadEngine(): Engine {
    val pinned =
      pinnedPacks.firstOrNull { it.role == ModelPackRole.LLM }
        ?: throw LlmUnavailableException("No pinned LLM pack")
    val row =
      try {
        modelPacks.getByRole(ModelPackRole.LLM)
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        throw LlmUnavailableException("Could not read the installed LLM row", error)
      }
    if (row == null || row.state != ModelPackState.INSTALLED) {
      throw LlmUnavailableException("The LLM pack is not installed")
    }
    if (!pinned.matchesInstalled(row)) {
      throw LlmUnavailableException("The installed LLM pack does not match the pin")
    }

    val path = modelFiles.finalPath(pinned.fileName)
    val file = File(path)
    if (!file.isFile) throw LlmUnavailableException("The installed LLM file is missing")
    if (file.length() != pinned.sizeBytes) {
      throw LlmUnavailableException("The installed LLM file size does not match the pin")
    }

    val startedAt = System.nanoTime()
    val config =
      EngineConfig(
        modelPath = path,
        backend = Backend.CPU(),
        cacheDir = context.cacheDir.path,
      )
    val loaded =
      try {
        Engine(config).also { it.initialize() }
      } catch (cancelled: CancellationException) {
        throw cancelled
      } catch (error: Exception) {
        // Never close an engine whose initialize() threw.
        throw LlmUnavailableException("The on-device engine could not start", error)
      }
    val loadMillis = (System.nanoTime() - startedAt) / 1_000_000
    Log.i(TAG, "model_load_ms=$loadMillis model_version=${pinned.version}")
    return loaded
  }

  private companion object {
    const val TAG = "LiteRtLmEngine"
  }
}
