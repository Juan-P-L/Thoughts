package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.TextEmbedder

/**
 * Test double for [TextEmbedder].
 *
 * Records every input in call order, returns a deterministic 768-float vector by default, and lets a
 * test inject a thrown error, a custom vector or a suspend side effect between calls.
 */
class FakeTextEmbedder : TextEmbedder {
  val inputs = mutableListOf<EmbeddingInput>()

  var vector: (EmbeddingInput) -> FloatArray = { input ->
    FloatArray(EMBEDDING_DIMENSIONS) { index -> (index + input.text.length).toFloat() }
  }

  var error: Throwable? = null

  var onEmbed: (suspend (EmbeddingInput) -> Unit)? = null

  override suspend fun embed(input: EmbeddingInput): FloatArray {
    onEmbed?.invoke(input)
    inputs.add(input)
    error?.let { throw it }
    return vector(input)
  }
}
