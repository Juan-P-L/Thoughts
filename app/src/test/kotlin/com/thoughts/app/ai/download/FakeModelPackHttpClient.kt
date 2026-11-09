package com.thoughts.app.ai.download

import com.thoughts.app.domain.download.ModelPackHttpClient
import com.thoughts.app.domain.download.ModelPackHttpRequest
import com.thoughts.app.domain.download.ModelPackHttpResponse
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Deterministic HTTP fake: records every request and serves bytes from a pluggable responder. */
class FakeModelPackHttpClient(
  var responder: suspend (ModelPackHttpRequest, Int) -> ModelPackHttpResponse = { _, _ ->
    error("FakeModelPackHttpClient responder was not configured")
  },
) : ModelPackHttpClient {
  val requests = mutableListOf<ModelPackHttpRequest>()

  override suspend fun execute(request: ModelPackHttpRequest): ModelPackHttpResponse {
    val index = requests.size
    requests += request
    return responder(request, index)
  }
}

fun modelPackResponse(
  statusCode: Int,
  content: ByteArray,
  rangeStart: Long? = null,
  totalBytes: Long? = content.size.toLong(),
  contentLength: Long? = content.size.toLong(),
  chunkSize: Int = 4,
): ModelPackHttpResponse = ModelPackHttpResponse(
  statusCode = statusCode,
  totalBytes = totalBytes,
  rangeStart = rangeStart,
  contentLength = contentLength,
  body = chunkedBody(content, chunkSize),
)

fun rangedResponse(
  content: ByteArray,
  rangeStart: Long,
  totalBytes: Long,
  chunkSize: Int = 4,
): ModelPackHttpResponse = modelPackResponse(
  statusCode = 206,
  content = content,
  rangeStart = rangeStart,
  totalBytes = totalBytes,
  contentLength = content.size.toLong(),
  chunkSize = chunkSize,
)

fun chunkedBody(content: ByteArray, chunkSize: Int = 4): Flow<ByteArray> = flow {
  var offset = 0
  while (offset < content.size) {
    val end = minOf(offset + chunkSize, content.size)
    emit(content.copyOfRange(offset, end))
    offset = end
  }
}

fun completingBody(content: ByteArray): Flow<ByteArray> = flow { emit(content) }

fun failingBody(prefix: ByteArray, error: Throwable): Flow<ByteArray> = flow {
  if (prefix.isNotEmpty()) emit(prefix)
  throw error
}

fun sha256Hex(content: ByteArray): String {
  val digest = MessageDigest.getInstance("SHA-256").digest(content)
  return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
}
