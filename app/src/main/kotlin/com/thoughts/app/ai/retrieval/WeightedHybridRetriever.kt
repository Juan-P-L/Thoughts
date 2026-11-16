package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.retrieval.HYBRID_CANDIDATE_LIMIT
import com.thoughts.app.domain.retrieval.HybridRetriever
import com.thoughts.app.domain.retrieval.HybridSearchResult
import com.thoughts.app.domain.retrieval.LexicalRetriever
import com.thoughts.app.domain.retrieval.MAX_CONTEXT_CHUNKS
import com.thoughts.app.domain.retrieval.SemanticRetriever
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Ask AI's combined retriever: one question, two pools, one bounded ranked context.
 *
 * The semantic retriever runs first, so an unavailable embedder fails fast before the full-corpus
 * lexical scan and only one heavy stage runs at a time on the device. Both retrieve
 * [HYBRID_CANDIDATE_LIMIT] raw candidates; [HybridScoreFusion] owns normalization, weighting,
 * thresholding, chunk union, the per-note cap and the token budget.
 *
 * Nothing is cached, persisted, retried or logged. [kotlinx.coroutines.CancellationException] and
 * retriever failures propagate unchanged, so an exhausted semantic candidate budget never triggers
 * a second attempt here. Note, question and chunk text are never logged.
 */
@Singleton
class WeightedHybridRetriever @Inject constructor(
  private val lexicalRetriever: LexicalRetriever,
  private val semanticRetriever: SemanticRetriever,
) : HybridRetriever {

  override suspend fun search(question: String, limit: Int): HybridSearchResult {
    require(limit in 1..MAX_CONTEXT_CHUNKS) {
      "limit must be between 1 and $MAX_CONTEXT_CHUNKS, was $limit"
    }
    if (question.isBlank()) return HybridSearchResult(emptyList(), 0, 0)

    val semantic = semanticRetriever.search(question, HYBRID_CANDIDATE_LIMIT)
    val lexical = lexicalRetriever.search(question, HYBRID_CANDIDATE_LIMIT)
    val hits = HybridScoreFusion.fuse(semantic.hits, lexical.hits, limit)
    return HybridSearchResult(
      hits = hits,
      lexicalCandidateCount = lexical.hits.size,
      semanticCandidateCount = semantic.hits.size,
    )
  }
}
