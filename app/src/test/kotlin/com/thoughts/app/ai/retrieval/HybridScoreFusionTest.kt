package com.thoughts.app.ai.retrieval

import com.thoughts.app.ai.prompting.SummaryPrompt
import com.thoughts.app.domain.retrieval.CONTEXT_ESTIMATED_TOKEN_BUDGET
import com.thoughts.app.domain.retrieval.HYBRID_LEXICAL_WEIGHT
import com.thoughts.app.domain.retrieval.HYBRID_SEMANTIC_WEIGHT
import com.thoughts.app.domain.retrieval.MIN_HYBRID_SCORE
import com.thoughts.app.domain.retrieval.estimatedContextTokens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure fusion arithmetic, checked against hand-calculated values.
 *
 * Every expectation here is `0.4 * lexical + 0.6 * semantic` evaluated by hand over max-normalized
 * lexical scores and `1 - distance` semantic scores; nothing is asserted from a recorded run.
 */
class HybridScoreFusionTest {

  @Test
  fun weightedNormalizedFusionMatchesTheHandCalculation() {
    val lexical =
      listOf(
        lexicalHit(chunkId = 1, score = 5.0, noteTitle = "Lexical one", text = "lexical text one"),
        lexicalHit(chunkId = 2, score = 2.5, noteTitle = "Lexical two", text = "lexical text two"),
      )
    val semantic =
      listOf(
        semanticHit(chunkId = 1, distance = 0.2, noteTitle = "Semantic one", text = "semantic text"),
        semanticHit(chunkId = 2, distance = 0.5),
      )

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 6)

    assertEquals(listOf(1L, 2L), hits.map { hit -> hit.chunkId })
    // chunk 1: raw 5.0 / max 5.0 = 1.0, similarity 1 - 0.2 = 0.8, fused 0.4 * 1.0 + 0.6 * 0.8.
    assertEquals(0.88, hits[0].score, EPSILON)
    assertEquals(1.0, hits[0].lexicalScore!!, EPSILON)
    assertEquals(0.8, hits[0].semanticSimilarity!!, EPSILON)
    // chunk 2: raw 2.5 / max 5.0 = 0.5, similarity 1 - 0.5 = 0.5, fused 0.4 * 0.5 + 0.6 * 0.5.
    assertEquals(0.5, hits[1].score, EPSILON)
    assertEquals(0.5, hits[1].lexicalScore!!, EPSILON)
    assertEquals(0.5, hits[1].semanticSimilarity!!, EPSILON)
    // The lexical hit is read last, so its metadata wins for a chunk found by both retrievers.
    assertEquals("Lexical one", hits[0].noteTitle)
    assertEquals("lexical text one", hits[0].text)
  }

  @Test
  fun missingModalityContributesZeroWithoutRenormalizingTheWeights() {
    val lexical = listOf(lexicalHit(chunkId = 1, score = 4.0))
    val semantic = listOf(semanticHit(chunkId = 2, distance = 0.2), semanticHit(chunkId = 3, distance = 0.4))

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 6)

    // Semantic-only evidence is absolute: 1 - 0.2 = 0.8, so 0.6 * 0.8 = 0.48 and it outranks the
    // lexical-only chunk, which tops out at exactly the lexical weight.
    assertEquals(listOf(2L, 1L), hits.map { hit -> hit.chunkId })
    assertEquals(0.48, hits[0].score, EPSILON)
    assertNull(hits[0].lexicalScore)
    assertEquals(0.8, hits[0].semanticSimilarity!!, EPSILON)
    assertEquals(HYBRID_LEXICAL_WEIGHT, hits[1].score, EPSILON)
    assertEquals(1.0, hits[1].lexicalScore!!, EPSILON)
    assertNull(hits[1].semanticSimilarity)
    // 0.6 * 0.6 = 0.36 would only be 0.4 if the weights were renormalized; it is dropped instead.
    assertTrue(hits.none { hit -> hit.chunkId == 3L })
  }

  @Test
  fun thresholdIsInclusiveAndNonFiniteScoresAreDropped() {
    val lexical =
      listOf(
        lexicalHit(chunkId = 1, score = 4.0),
        lexicalHit(chunkId = 2, score = Double.NaN),
        lexicalHit(chunkId = 3, score = Double.POSITIVE_INFINITY),
        lexicalHit(chunkId = 4, score = 0.0),
      )
    val semantic =
      listOf(
        semanticHit(chunkId = 5, distance = 0.34),
        semanticHit(chunkId = 6, distance = 0.33),
        semanticHit(chunkId = 7, distance = Double.NaN),
      )

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 8)

    // 0.4 * 1.0 is exactly the floor and is kept; 0.6 * 0.66 = 0.396 is dropped; 0.6 * 0.67 = 0.402.
    assertEquals(listOf(6L, 1L), hits.map { hit -> hit.chunkId })
    assertEquals(0.402, hits[0].score, EPSILON)
    assertEquals(MIN_HYBRID_SCORE, hits[1].score, 0.0)
    // No candidates at all, and no candidate above the floor, both mean "no context".
    assertTrue(HybridScoreFusion.fuse(emptyList(), emptyList(), limit = 6).isEmpty())
    assertTrue(
      HybridScoreFusion.fuse(
        semanticHits = listOf(semanticHit(chunkId = 9, distance = 0.9)),
        lexicalHits = emptyList(),
        limit = 6,
      ).isEmpty(),
    )
  }

  @Test
  fun duplicateChunkIdsUnionToOneEntryWithTheBestScoresAndLexicalMetadata() {
    val lexical =
      listOf(
        lexicalHit(chunkId = 1, score = 3.0, noteTitle = "Lexical title", text = "lexical text"),
        lexicalHit(chunkId = 1, score = 5.0, noteTitle = "Lexical title", text = "lexical text"),
        lexicalHit(chunkId = 2, score = 2.0),
      )
    val semantic =
      listOf(
        semanticHit(chunkId = 1, distance = 0.4, noteTitle = "Semantic title", text = "semantic text"),
        semanticHit(chunkId = 1, distance = 0.1, noteTitle = "Semantic title", text = "semantic text"),
        semanticHit(chunkId = 2, distance = 0.9),
      )

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 6)

    // Best raw score 5.0 / max 5.0 and closest distance 0.1: one entry, 0.4 * 1.0 + 0.6 * 0.9.
    assertEquals(listOf(1L), hits.map { hit -> hit.chunkId })
    assertEquals(0.94, hits[0].score, EPSILON)
    assertEquals(1.0, hits[0].lexicalScore!!, EPSILON)
    assertEquals(0.9, hits[0].semanticSimilarity!!, EPSILON)
    assertEquals("Lexical title", hits[0].noteTitle)
    assertEquals("lexical text", hits[0].text)
  }

  @Test
  fun atMostThreeChunksPerNoteSurviveAndOtherNotesStillRank() {
    // Note 1 has four strong chunks; 2 and 3 have one each. Every chunk also has similarity 1.0.
    val lexical =
      listOf(
        lexicalHit(chunkId = 1, noteId = 11, score = 4.0),
        lexicalHit(chunkId = 2, noteId = 11, score = 3.0),
        lexicalHit(chunkId = 3, noteId = 11, score = 2.0),
        lexicalHit(chunkId = 4, noteId = 11, score = 1.0),
        lexicalHit(chunkId = 5, noteId = 12, score = 4.0),
        lexicalHit(chunkId = 6, noteId = 13, score = 1.0),
      )
    val semantic =
      listOf(1L, 2L, 3L, 4L, 5L, 6L).map { chunkId -> semanticHit(chunkId = chunkId, distance = 0.0) }
        // Semantic hits carry the note ids the lexical hits define.
        .mapIndexed { index, hit ->
          hit.copy(noteId = lexical[index].noteId, noteTitle = lexical[index].noteTitle)
        }

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 6)

    // 4 is the fourth chunk of note 11 and is dropped; the remaining notes keep their chunks.
    assertEquals(listOf(1L, 5L, 2L, 3L, 6L), hits.map { hit -> hit.chunkId })
    assertEquals(3, hits.count { hit -> hit.noteId == 11L })
    assertTrue(hits.none { hit -> hit.chunkId == 4L })
  }

  @Test
  fun limitCapsTheRetainedContextAtEight() {
    val lexical = (1L..10L).map { chunkId -> lexicalHit(chunkId = chunkId, score = 1.0) }
    val semantic = (1L..10L).map { chunkId -> semanticHit(chunkId = chunkId, distance = 0.0) }

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 8)

    assertEquals(8, hits.size)
    assertEquals((1L..8L).toList(), hits.map { hit -> hit.chunkId })
  }

  @Test
  fun tiesBreakBySemanticThenLexicalThenChunkId() {
    // Hand-calculated exact tie at 0.7: 0.4 * 0.25 + 0.6 * 1.0 and 0.4 * 1.0 + 0.6 * 0.5. The chunk
    // with the higher semantic similarity has the higher chunk id, so only the semantic key can put
    // it first.
    val lexical =
      listOf(
        lexicalHit(chunkId = 40, score = 2.0),
        lexicalHit(chunkId = 3, score = 8.0),
        lexicalHit(chunkId = 20, score = 4.0),
        lexicalHit(chunkId = 10, score = 4.0),
        lexicalHit(chunkId = 5, score = 8.0),
      )
    val semantic =
      listOf(
        semanticHit(chunkId = 40, distance = 0.0),
        semanticHit(chunkId = 3, distance = 0.5),
        semanticHit(chunkId = 20, distance = 0.5),
        semanticHit(chunkId = 10, distance = 0.5),
      )

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 8)

    // 40 and 3 tie at 0.7 (semantic decides); 20 and 10 tie at 0.5 with equal semantic (id decides);
    // 5 is a lexical-only chunk at exactly the floor.
    assertEquals(listOf(40L, 3L, 10L, 20L, 5L), hits.map { hit -> hit.chunkId })
    assertEquals(0.7, hits[0].score, EPSILON)
    assertEquals(hits[0].score, hits[1].score, 0.0)
    assertEquals(1.0, hits[0].semanticSimilarity!!, EPSILON)
    assertEquals(0.5, hits[1].semanticSimilarity!!, EPSILON)
    assertEquals(hits[2].score, hits[3].score, 0.0)
    assertEquals(0.5, hits[2].score, EPSILON)
    assertEquals(MIN_HYBRID_SCORE, hits[4].score, 0.0)
  }

  @Test
  fun theBudgetSkipsAnOversizedChunkInsteadOfTruncatingAndKeepsScanning() {
    val lexical =
      listOf(
        lexicalHit(chunkId = 1, noteId = 1, score = 4.0, noteTitle = "t", text = "a".repeat(160)),
        lexicalHit(chunkId = 2, noteId = 2, score = 3.0, noteTitle = "t", text = "b".repeat(160)),
        lexicalHit(chunkId = 3, noteId = 3, score = 2.0, noteTitle = "t", text = "c".repeat(80)),
        lexicalHit(chunkId = 4, noteId = 4, score = 1.0, noteTitle = "t", text = "d".repeat(40)),
      )
    val semantic =
      (1L..4L).map { chunkId -> semanticHit(chunkId = chunkId, noteId = chunkId, distance = 0.0) }

    // Each chunk costs 16 + 1 + ceil(text / 4): 160 chars = 57, 80 chars = 37, 40 chars = 27.
    assertEquals(57, estimatedContextTokens("t", "a".repeat(160)))
    assertEquals(37, estimatedContextTokens("t", "c".repeat(80)))

    val hits =
      HybridScoreFusion.fuse(
        semanticHits = semantic,
        lexicalHits = lexical,
        limit = 6,
        tokenBudget = 100,
      )

    // 57 fits (43 left), 57 does not, 37 fits (6 left), and the last 27 does not. No truncation.
    assertEquals(listOf(1L, 3L), hits.map { hit -> hit.chunkId })
    assertEquals("a".repeat(160), hits[0].text)
  }

  @Test
  fun aSingleOversizedChunkYieldsNoContextAtTheProductionBudget() {
    val oversized = "a".repeat(4 * 2_000)
    val lexical = listOf(lexicalHit(chunkId = 1, score = 1.0, noteTitle = "note", text = oversized))
    val semantic = listOf(semanticHit(chunkId = 1, distance = 0.0))

    val hits = HybridScoreFusion.fuse(semanticHits = semantic, lexicalHits = lexical, limit = 6)

    assertTrue(estimatedContextTokens("note", oversized) > CONTEXT_ESTIMATED_TOKEN_BUDGET)
    assertTrue(hits.isEmpty())
  }

  @Test
  fun estimatedContextTokensMirrorsTheSummaryBudgetArithmetic() {
    assertEquals(
      SummaryPrompt.CONTEXT_TOKENS - SummaryPrompt.OUTPUT_RESERVE_TOKENS - SummaryPrompt.PROMPT_RESERVE_TOKENS,
      CONTEXT_ESTIMATED_TOKEN_BUDGET,
    )
    assertEquals(1_336, CONTEXT_ESTIMATED_TOKEN_BUDGET)
    // 16 overhead + ceil(4 / 4) title + ceil(8 / 4) text.
    assertEquals(19, estimatedContextTokens("abcd", "12345678"))
    assertEquals(16, estimatedContextTokens("", ""))
    // The weights are used literally: together they cover the full range, with no renormalization.
    assertEquals(1.0, HYBRID_LEXICAL_WEIGHT + HYBRID_SEMANTIC_WEIGHT, 0.0)
  }

  private companion object {
    const val EPSILON = 1e-12
  }
}
