package com.thoughts.app.domain.repository

import com.thoughts.app.domain.model.Chunk

/** Current title and an original-text chunk, validated against the same note snapshot. */
data class LexicalDocument(val chunk: Chunk, val noteTitle: String)

interface LexicalCorpusRepository {
  /**
   * Reads one coherent committed snapshot. Only active CHUNKED/INDEXED notes with valid current
   * chunk versions, offsets, text and hashes contribute. No embeddings or models are required.
   */
  suspend fun snapshot(): List<LexicalDocument>
}
