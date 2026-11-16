package com.thoughts.app.domain.retrieval

import kotlin.math.ceil

/**
 * One chunk of the ranked Ask AI context.
 *
 * [score] is the fused value in `0.0..1.0`; [lexicalScore] and [semanticSimilarity] are the
 * normalized components, and each is `null` when the chunk came from the other retriever only. A
 * missing component contributes `0.0` to the fused score: the weights are never renormalized, so a
 * lexical-only chunk tops out at [HYBRID_LEXICAL_WEIGHT] and a semantic-only chunk at
 * [HYBRID_SEMANTIC_WEIGHT].
 */
data class HybridChunk(
  val chunkId: Long,
  val noteId: Long,
  val noteTitle: String,
  val ordinal: Int,
  val text: String,
  val startOffset: Int,
  val endOffset: Int,
  val score: Double,
  val lexicalScore: Double?,
  val semanticSimilarity: Double?,
)

/**
 * The bounded context for one question.
 *
 * The two counts are the raw pool sizes the retrievers returned before fusion and filtering, so a
 * caller can tell an empty index from an empty relevant set. An all-below-threshold or empty index
 * produces an empty [hits] list; no placeholder chunk is ever invented.
 */
data class HybridSearchResult(
  val hits: List<HybridChunk>,
  val lexicalCandidateCount: Int,
  val semanticCandidateCount: Int,
)

/**
 * The single Ask AI retrieval port: question in, ranked and bounded context out.
 *
 * This is a domain type, like [SemanticRetriever] and [LexicalRetriever], so a later Ask AI
 * ViewModel can depend on it without importing the `ai` or `data` package. Implementations run both
 * retrievers for the same question, normalize and fuse their raw scores, threshold, deduplicate
 * chunks, cap chunks per note and fit the model context budget. Nothing is cached or persisted.
 */
interface HybridRetriever {
  /**
   * Ranks the chunks relevant to [question].
   *
   * [limit] must be in `1..`[MAX_CONTEXT_CHUNKS]. A blank question returns an empty result without
   * touching either retriever. Retriever failures and [kotlinx.coroutines.CancellationException]
   * propagate unchanged; no partial result is returned.
   */
  suspend fun search(question: String, limit: Int = DEFAULT_CONTEXT_CHUNKS): HybridSearchResult
}

/** Weight of the pool-relative lexical component in the fused score. */
const val HYBRID_LEXICAL_WEIGHT = 0.4

/** Weight of the absolute semantic-similarity component in the fused score. */
const val HYBRID_SEMANTIC_WEIGHT = 0.6

/** Inclusive fused-score floor; anything below it is not context. */
const val MIN_HYBRID_SCORE = 0.4

/** Chunks returned when the caller does not ask for a different amount. */
const val DEFAULT_CONTEXT_CHUNKS = 6

/** Upper bound the retriever accepts, so one question cannot produce an unbounded context. */
const val MAX_CONTEXT_CHUNKS = 8

/** Raw candidates requested from both retrievers before fusion. */
const val HYBRID_CANDIDATE_LIMIT = MAX_RESULT_LIMIT

/** Distinct chunks one note may contribute to the context. */
const val MAX_CHUNKS_PER_NOTE = 3

/**
 * Estimated context tokens available to retrieved chunks.
 *
 * Mirrors the accepted summary budget: `2,048 - 512 - 200 = 1,336`. It is a conservative
 * character-based ceiling, not a measured tokenizer count.
 */
const val CONTEXT_ESTIMATED_TOKEN_BUDGET = 1_336

/** Per-chunk title/label overhead added to the character estimate. */
const val CONTEXT_CHUNK_OVERHEAD_TOKENS = 16

/**
 * Conservative token estimate of one rendered chunk: [CONTEXT_CHUNK_OVERHEAD_TOKENS] plus the note
 * title and the chunk text at `ceil(chars / 4)`. Same arithmetic as the summary prompt budget.
 */
fun estimatedContextTokens(title: String, text: String): Int =
  CONTEXT_CHUNK_OVERHEAD_TOKENS + estimatedTokens(title) + estimatedTokens(text)

private fun estimatedTokens(text: String): Int =
  if (text.isEmpty()) 0 else ceil(text.length / 4.0).toInt()
