package com.thoughts.app.domain.inference

import kotlinx.coroutines.flow.Flow

/**
 * One on-device language-model request.
 *
 * [systemInstruction] is fixed for the request, [prompt] carries the user content, and
 * [maxOutputTokens] is the generation cap the adapter should pass to the runtime. The request is
 * deliberately free of Android or LiteRT-LM types so the `feature` layer can depend on the
 * summarization port without reaching into `ai`.
 */
data class LanguageModelRequest(
  val systemInstruction: String,
  val prompt: String,
  val maxOutputTokens: Int,
  val temperature: Double = 0.2,
)

/**
 * Domain port for a text-only, on-device language model.
 *
 * Implementations stream text deltas as they are produced. Cancelling the collector cancels the
 * underlying request; the implementation owns the engine thread, conversation lifetime and cleanup.
 * A missing or mismatched installed model is reported as [LlmUnavailableException] so callers can
 * show an engine error instead of a generic generation failure.
 */
interface LlmEngine {
  /** Streams text deltas. Cancelling the collector cancels the request. */
  fun generate(request: LanguageModelRequest): Flow<String>
}

/** The installed language model is missing, stale, or failed to initialize. */
class LlmUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
