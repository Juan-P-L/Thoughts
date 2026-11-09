package com.thoughts.app.domain.download

import kotlinx.coroutines.flow.Flow

/** One HTTPS GET for a model pack. [rangeStart] is null for a fresh request. */
data class ModelPackHttpRequest(
  val url: String,
  val rangeStart: Long? = null,
)

/**
 * A streaming HTTP response.
 *
 * [body] is a cold flow so cancellation is cooperative and tests can serve bytes without a socket.
 * [rangeStart] and [totalBytes] come from a `Content-Range` header when present.
 */
data class ModelPackHttpResponse(
  val statusCode: Int,
  val totalBytes: Long? = null,
  val rangeStart: Long? = null,
  val contentLength: Long? = null,
  val body: Flow<ByteArray>,
)

/** Injectable HTTP port. Production uses `HttpURLConnection`; tests use a deterministic fake. */
interface ModelPackHttpClient {
  suspend fun execute(request: ModelPackHttpRequest): ModelPackHttpResponse
}
