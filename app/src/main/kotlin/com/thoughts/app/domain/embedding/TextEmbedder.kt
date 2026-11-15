package com.thoughts.app.domain.embedding

/**
 * Which side of a retrieval pair an input belongs to.
 *
 * [DOCUMENT] is a stored chunk that carries the note title; [QUERY] is a later Ask AI question and
 * carries no title. The mapping to the runtime's retrieval formats is the adapter's job.
 */
enum class EmbeddingRole {
  DOCUMENT,
  QUERY,
}

/**
 * One text to embed.
 *
 * [title] is only meaningful for [EmbeddingRole.DOCUMENT] and is ignored for queries. The port
 * deliberately carries raw note text: enforcing the model's input budget belongs to the adapter,
 * which is the only place that knows the runtime template.
 */
data class EmbeddingInput(
  val role: EmbeddingRole,
  val title: String? = null,
  val text: String,
)

/**
 * The on-device text embedding port.
 *
 * Implementations either return exactly [EMBEDDING_DIMENSIONS] finite floats for the input or throw
 * [EmbeddingUnavailableException]. They never return a short, null, quantized, or non-finite vector,
 * and they never leak note text into logs. The runtime handle is owned by the implementation and is
 * reused for every call.
 */
interface TextEmbedder {
  suspend fun embed(input: EmbeddingInput): FloatArray
}

/**
 * The embedding capability cannot produce a vector right now.
 *
 * Raised for a missing or mismatched model pack, a missing or wrongly sized model file, a native
 * load/inference failure, and an invalid (wrong length or non-finite) model output. It is not
 * transient: retrying the same input immediately would fail the same way.
 */
class EmbeddingUnavailableException(
  message: String,
  cause: Throwable? = null,
) : Exception(message, cause)

/** Model family written to [com.thoughts.app.domain.model.Embedding.modelId]. */
const val EMBEDDING_MODEL_ID = "embeddinggemma-300m"

/** EmbeddingGemma 300M vector length, and the dimension of the persisted HNSW index. */
const val EMBEDDING_DIMENSIONS = 768
