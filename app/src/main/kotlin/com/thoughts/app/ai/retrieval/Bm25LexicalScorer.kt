package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.repository.LexicalDocument
import com.thoughts.app.domain.retrieval.LexicallyScoredChunk
import com.thoughts.app.domain.retrieval.LexicalSearchResult
import kotlin.math.ln

/** Pure calculation over transient metadata; no database, model, cache or global corpus state. */
class Bm25LexicalScorer(private val tokenizer: LexicalTokenizer = LexicalTokenizer()) {
  fun score(
    queryTokens: List<String>,
    corpus: List<LexicalDocument>,
    limit: Int,
    checkActive: () -> Unit = {},
  ): LexicalSearchResult {
    checkActive()
    val query = queryTokens.distinct().sorted()
    val documents = corpus.distinctBy { it.chunk.id }.sortedBy { it.chunk.id }.map { source ->
      checkActive()
      val body = tokenizer.tokenize(source.chunk.text, checkActive)
      val title = tokenizer.tokenize(source.noteTitle, checkActive).toSet()
      Document(source, body.groupingBy { it }.eachCount(), body.size, title)
    }
    if (query.isEmpty() || documents.isEmpty()) return LexicalSearchResult(emptyList(), documents.size)
    val averageLength = (documents.sumOf { it.length.toLong() }.toDouble() / documents.size).coerceAtLeast(1.0)
    val frequencies = mutableMapOf<String, Int>()
    documents.forEach { document ->
      checkActive()
      query.forEach { token ->
        checkActive()
        if (token in document.body || token in document.title) {
          frequencies[token] = (frequencies[token] ?: 0) + 1
        }
      }
    }
    val hits = documents.mapNotNull { document ->
      checkActive()
      var score = 0.0
      query.forEach { token ->
        checkActive()
        val df = frequencies[token] ?: 0
        val idf = ln(1.0 + (documents.size - df + 0.5) / (df + 0.5))
        val tf = (document.body[token] ?: 0).toDouble()
        val body = if (tf == 0.0) 0.0 else {
          tf * (K1 + 1) / (tf + K1 * (1 - B + B * document.length / averageLength))
        }
        score += idf * (body + if (token in document.title) TITLE_BOOST else 0.0)
      }
      if (!score.isFinite() || score <= 0.0) return@mapNotNull null
      val chunk = document.source.chunk
      LexicallyScoredChunk(chunk.id, chunk.noteId, document.source.noteTitle, chunk.ordinal,
        chunk.text, chunk.startOffset, chunk.endOffset, score)
    }.sortedWith(compareByDescending<LexicallyScoredChunk> { it.score }.thenBy { it.chunkId }).take(limit)
    checkActive()
    return LexicalSearchResult(hits, documents.size)
  }

  private data class Document(
    val source: LexicalDocument,
    val body: Map<String, Int>,
    val length: Int,
    val title: Set<String>,
  )

  companion object {
    private const val K1 = 1.2
    private const val B = 0.75
    private const val TITLE_BOOST = 2.0
  }
}
