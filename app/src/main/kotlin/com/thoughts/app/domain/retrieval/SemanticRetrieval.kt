package com.thoughts.app.domain.retrieval

/**
 * One stored chunk that matched a question by meaning.
 *
 * [distance] is ObjectBox's raw cosine distance (lower is closer). It is deliberately not converted
 * into a similarity: normalization and relevance thresholds belong to hybrid ranking.
 */
data class RetrievedChunk(
  val chunkId: Long,
  val noteId: Long,
  val noteTitle: String,
  val ordinal: Int,
  val text: String,
  val startOffset: Int,
  val endOffset: Int,
  val distance: Double,
)

/**
 * The bounded outcome of one semantic search.
 *
 * [examinedCandidates] is how many stored neighbours the index returned, before deleted, stale or
 * orphaned sources were dropped. [candidateLimitReached] reports that the index used its whole
 * candidate budget, so a caller may decide to retry with a larger budget; nothing retries here.
 */
data class SemanticSearchResult(
  val hits: List<RetrievedChunk>,
  val examinedCandidates: Int,
  val candidateLimitReached: Boolean,
)

/**
 * One stored embedding returned by the nearest-neighbour query, before it is mapped to a live chunk
 * and note.
 */
data class EmbeddingNeighbor(
  val embeddingId: Long,
  val chunkId: Long,
  val modelId: String,
  val distance: Double,
)

/**
 * Matches a question against the local vector index.
 *
 * This is a domain port, like [com.thoughts.app.domain.ai.SelectionSummaryGenerator]: a later Ask AI
 * ViewModel can depend on it without importing the `ai` or `data` packages. Implementations embed the
 * question as a query, bound the number of candidates, and drop results whose source is no longer
 * live and indexed.
 */
interface SemanticRetriever {
  /**
   * Retrieves at most [limit] chunks whose stored embeddings are nearest to [question].
   *
   * [limit] must be in `1..`[MAX_RESULT_LIMIT]. The embedder is called once even when the index is
   * empty, and an unavailable embedder propagates
   * [com.thoughts.app.domain.embedding.EmbeddingUnavailableException] unchanged.
   */
  suspend fun search(question: String, limit: Int = DEFAULT_RESULT_LIMIT): SemanticSearchResult
}

/** Hits returned when the caller does not ask for a different amount. */
const val DEFAULT_RESULT_LIMIT = 8

/** Upper bound the retriever accepts, so a caller cannot turn one question into a wide scan. */
const val MAX_RESULT_LIMIT = 20

/** Stored neighbours requested per wanted hit; extra candidates absorb deleted or stale sources. */
const val CANDIDATE_FACTOR = 4

/** Hard ceiling on stored neighbours per search, independent of the requested limit. */
const val MAX_CANDIDATES = 50

/** Stored neighbours to request for [limit] wanted hits: `min(limit * 4, 50)`. */
fun candidateBudget(limit: Int): Int = (limit * CANDIDATE_FACTOR).coerceAtMost(MAX_CANDIDATES)
