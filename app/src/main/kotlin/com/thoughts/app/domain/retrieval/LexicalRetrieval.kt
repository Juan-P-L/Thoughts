package com.thoughts.app.domain.retrieval

/** One current source chunk with a raw positive BM25-lite score (higher is better). */
data class LexicallyScoredChunk(
  val chunkId: Long,
  val noteId: Long,
  val noteTitle: String,
  val ordinal: Int,
  val text: String,
  val startOffset: Int,
  val endOffset: Int,
  val score: Double,
)

/** [scoredChunkCount] is the complete eligible corpus size, including nonmatching chunks. */
data class LexicalSearchResult(
  val hits: List<LexicallyScoredChunk>,
  val scoredChunkCount: Int,
  val scorerVersion: Int = LEXICAL_SCORER_VERSION,
)

/** Model-free exact-token retrieval. Fusion, thresholds and note deduplication belong to ranking. */
interface LexicalRetriever {
  /** Limits returned hits, not corpus statistics. Invalid limits fail before any storage access. */
  suspend fun search(question: String, limit: Int = DEFAULT_RESULT_LIMIT): LexicalSearchResult
}

/** Versions tokenization, stopwords, scoring and title weighting together. */
const val LEXICAL_SCORER_VERSION = 1
