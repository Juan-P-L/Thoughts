package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.retrieval.CONTEXT_ESTIMATED_TOKEN_BUDGET
import com.thoughts.app.domain.retrieval.HYBRID_LEXICAL_WEIGHT
import com.thoughts.app.domain.retrieval.HYBRID_SEMANTIC_WEIGHT
import com.thoughts.app.domain.retrieval.HybridChunk
import com.thoughts.app.domain.retrieval.LexicallyScoredChunk
import com.thoughts.app.domain.retrieval.MAX_CHUNKS_PER_NOTE
import com.thoughts.app.domain.retrieval.MIN_HYBRID_SCORE
import com.thoughts.app.domain.retrieval.RetrievedChunk
import com.thoughts.app.domain.retrieval.estimatedContextTokens

/**
 * Pure weighted fusion of one semantic pool and one lexical pool.
 *
 * It has no coroutines, storage, logging or cache: the same two pools always produce the same list.
 * The scales are made comparable without renormalizing the weights:
 *
 * - lexical: `raw / maxRaw` over the fixed candidate pool, so the strongest lexical hit is `1.0`;
 * - semantic: `(1 - distance)` clamped to `0.0..1.0`, an absolute cosine similarity;
 * - fused: `0.4 * lexical + 0.6 * semantic`, with an absent component contributing `0.0`.
 *
 * A chunk id in both pools becomes one entry with the best lexical score and the closest distance.
 * Entries below [MIN_HYBRID_SCORE] or with a non-finite value are dropped, ties break by higher
 * semantic similarity, then higher lexical score, then ascending chunk id, at most
 * [MAX_CHUNKS_PER_NOTE] chunks survive per note, and chunks are added in fused-rank order while they
 * fit [tokenBudget]. An oversized chunk is skipped without truncation and does not stop the scan.
 */
object HybridScoreFusion {

  /**
   * Returns the retained context chunks, at most [limit], in fused-rank order.
   *
   * [tokenBudget] defaults to the production [CONTEXT_ESTIMATED_TOKEN_BUDGET]; tests may pass a
   * smaller budget to prove the under-fill rule.
   */
  fun fuse(
    semanticHits: List<RetrievedChunk>,
    lexicalHits: List<LexicallyScoredChunk>,
    limit: Int,
    tokenBudget: Int = CONTEXT_ESTIMATED_TOKEN_BUDGET,
  ): List<HybridChunk> {
    if (limit <= 0 || tokenBudget <= 0) return emptyList()

    val bestLexical = bestLexicalByChunkId(lexicalHits)
    val bestSemantic = bestSemanticByChunkId(semanticHits)
    if (bestLexical.isEmpty() && bestSemantic.isEmpty()) return emptyList()

    val maxRawLexical = bestLexical.values.maxOfOrNull { hit -> hit.score } ?: 0.0
    val chunkIds = LinkedHashSet<Long>(bestLexical.size + bestSemantic.size)
    chunkIds.addAll(bestLexical.keys)
    chunkIds.addAll(bestSemantic.keys)

    val candidates = ArrayList<Candidate>(chunkIds.size)
    for (chunkId in chunkIds) {
      val lexicalHit = bestLexical[chunkId]
      val semanticHit = bestSemantic[chunkId]
      val lexicalScore =
        lexicalHit?.let { hit -> if (maxRawLexical > 0.0) (hit.score / maxRawLexical).coerceIn(0.0, 1.0) else null }
      val semanticSimilarity = semanticHit?.let { hit -> (1.0 - hit.distance).coerceIn(0.0, 1.0) }
      val score =
        HYBRID_LEXICAL_WEIGHT * (lexicalScore ?: 0.0) +
          HYBRID_SEMANTIC_WEIGHT * (semanticSimilarity ?: 0.0)
      if (!score.isFinite() || score < MIN_HYBRID_SCORE) continue
      candidates.add(
        Candidate(
          chunkId = chunkId,
          // Source fields come from the lexical hit when both pools contain the chunk, because that
          // read happens after the semantic pass; otherwise from whichever pool found it.
          source = sourceFields(lexicalHit, semanticHit),
          score = score,
          lexicalScore = lexicalScore,
          semanticSimilarity = semanticSimilarity,
        ),
      )
    }

    val ranked =
      candidates.sortedWith(
        compareByDescending<Candidate> { candidate -> candidate.score }
          .thenByDescending { candidate -> candidate.semanticSimilarity ?: 0.0 }
          .thenByDescending { candidate -> candidate.lexicalScore ?: 0.0 }
          .thenBy { candidate -> candidate.chunkId },
      )

    val retained = ArrayList<HybridChunk>(minOf(limit, ranked.size))
    val chunksPerNote = HashMap<Long, Int>()
    var remainingTokens = tokenBudget
    for (candidate in ranked) {
      if (retained.size == limit) break
      val source = candidate.source
      if ((chunksPerNote[source.noteId] ?: 0) >= MAX_CHUNKS_PER_NOTE) continue
      val tokens = estimatedContextTokens(source.noteTitle, source.text)
      // Skip, do not truncate: a later smaller chunk may still fit the remaining budget.
      if (tokens > remainingTokens) continue
      remainingTokens -= tokens
      chunksPerNote[source.noteId] = (chunksPerNote[source.noteId] ?: 0) + 1
      retained.add(
        HybridChunk(
          chunkId = candidate.chunkId,
          noteId = source.noteId,
          noteTitle = source.noteTitle,
          ordinal = source.ordinal,
          text = source.text,
          startOffset = source.startOffset,
          endOffset = source.endOffset,
          score = candidate.score,
          lexicalScore = candidate.lexicalScore,
          semanticSimilarity = candidate.semanticSimilarity,
        ),
      )
    }
    return retained
  }

  private fun bestLexicalByChunkId(
    lexicalHits: List<LexicallyScoredChunk>,
  ): Map<Long, LexicallyScoredChunk> {
    val best = LinkedHashMap<Long, LexicallyScoredChunk>()
    for (hit in lexicalHits) {
      if (!hit.score.isFinite() || hit.score <= 0.0) continue
      val existing = best[hit.chunkId]
      if (existing == null || hit.score > existing.score) best[hit.chunkId] = hit
    }
    return best
  }

  private fun bestSemanticByChunkId(semanticHits: List<RetrievedChunk>): Map<Long, RetrievedChunk> {
    val best = LinkedHashMap<Long, RetrievedChunk>()
    for (hit in semanticHits) {
      if (!hit.distance.isFinite()) continue
      val existing = best[hit.chunkId]
      if (existing == null || hit.distance < existing.distance) best[hit.chunkId] = hit
    }
    return best
  }

  private fun sourceFields(
    lexicalHit: LexicallyScoredChunk?,
    semanticHit: RetrievedChunk?,
  ): SourceFields {
    if (lexicalHit != null) {
      return SourceFields(
        noteId = lexicalHit.noteId,
        noteTitle = lexicalHit.noteTitle,
        ordinal = lexicalHit.ordinal,
        text = lexicalHit.text,
        startOffset = lexicalHit.startOffset,
        endOffset = lexicalHit.endOffset,
      )
    }
    val semantic = requireNotNull(semanticHit) { "A candidate must come from one of the pools" }
    return SourceFields(
      noteId = semantic.noteId,
      noteTitle = semantic.noteTitle,
      ordinal = semantic.ordinal,
      text = semantic.text,
      startOffset = semantic.startOffset,
      endOffset = semantic.endOffset,
    )
  }

  private data class SourceFields(
    val noteId: Long,
    val noteTitle: String,
    val ordinal: Int,
    val text: String,
    val startOffset: Int,
    val endOffset: Int,
  )

  private data class Candidate(
    val chunkId: Long,
    val source: SourceFields,
    val score: Double,
    val lexicalScore: Double?,
    val semanticSimilarity: Double?,
  )
}
