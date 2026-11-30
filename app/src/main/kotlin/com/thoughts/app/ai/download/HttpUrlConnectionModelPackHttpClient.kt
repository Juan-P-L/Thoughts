package com.thoughts.app.ai.download

import com.thoughts.app.domain.download.ModelPackHttpClient
import com.thoughts.app.domain.download.ModelPackHttpRequest
import com.thoughts.app.domain.download.ModelPackHttpResponse
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext

/**
 * Production HTTP client backed by `java.net.HttpURLConnection`.
 *
 * It issues one HTTPS GET, asks for an identity encoding so a resumed request maps to exact bytes,
 * follows redirects through the platform, and streams 64 KiB chunks. The connection is disconnected
 * when the body flow finishes or is cancelled. No third-party HTTP library is added.
 */
class HttpUrlConnectionModelPackHttpClient : ModelPackHttpClient {

  override suspend fun execute(request: ModelPackHttpRequest): ModelPackHttpResponse =
    withContext(Dispatchers.IO) {
      ModelPackHttpTestObserver.beforeRequest()
      val url = URL(request.url)
      require(url.protocol.equals("https", ignoreCase = true)) {
        "Model pack downloads require HTTPS: ${request.url}"
      }

      val connection = (url.openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = CONNECT_TIMEOUT_MILLIS
        readTimeout = READ_TIMEOUT_MILLIS
        instanceFollowRedirects = true
        setRequestProperty("Accept-Encoding", "identity")
        request.rangeStart?.takeIf { it > 0 }?.let { start ->
          setRequestProperty("Range", rangeHeader(start))
        }
      }

      try {
        connection.connect()
        val statusCode = connection.responseCode
        val contentRange = parseContentRange(connection.getHeaderField("Content-Range"))
        val contentLength = connection.contentLengthLong.takeIf { it >= 0 }
        val body = if (statusCode in 200..299) {
          bodyFlow(connection, statusCode)
        } else {
          // Error responses are never read by the engine; release the connection immediately.
          connection.disconnect()
          emptyFlow()
        }
        ModelPackHttpResponse(
          statusCode = statusCode,
          totalBytes = contentRange?.total ?: if (statusCode == 200) contentLength else null,
          rangeStart = contentRange?.start,
          contentLength = contentLength,
          body = body,
        )
      } catch (error: Throwable) {
        connection.disconnect()
        throw error
      }
    }

  private fun bodyFlow(connection: HttpURLConnection, statusCode: Int): Flow<ByteArray> = flow {
    try {
      val stream = if (statusCode in 200..299) {
        connection.inputStream
      } else {
        connection.errorStream
      }
      if (stream == null) return@flow
      stream.use { input ->
        val buffer = ByteArray(BODY_CHUNK_BYTES)
        while (true) {
          currentCoroutineContext().ensureActive()
          val read = input.read(buffer)
          if (read < 0) break
          if (read > 0) emit(buffer.copyOf(read))
        }
      }
    } finally {
      connection.disconnect()
    }
  }.flowOn(Dispatchers.IO)

  private companion object {
    const val CONNECT_TIMEOUT_MILLIS = 15_000
    const val READ_TIMEOUT_MILLIS = 30_000
    const val BODY_CHUNK_BYTES = 64 * 1024
  }
}
