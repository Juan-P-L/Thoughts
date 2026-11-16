package com.thoughts.app.ai.retrieval

import com.thoughts.app.domain.retrieval.HYBRID_CANDIDATE_LIMIT
import com.thoughts.app.domain.retrieval.HybridSearchResult
import com.thoughts.app.domain.retrieval.LexicalSearchResult
import com.thoughts.app.domain.retrieval.SemanticSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Orchestration only: validation, call order, propagation and the absence of retries or caching.
 * The fusion arithmetic is proven by [HybridScoreFusionTest].
 */
class HybridRetrieverTest {

  @Test
  fun defaultIsSixChunksAndTheMaximumIsEight() = runTest {
    val semantic = semanticPool()
    val lexical = lexicalPool()
    val retriever = WeightedHybridRetriever(lexical, semantic)

    val defaultResult = retriever.search("launch plan")
    val maximumResult = retriever.search("launch plan", limit = 8)

    assertEquals(6, defaultResult.hits.size)
    assertEquals(8, maximumResult.hits.size)
    assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), defaultResult.hits.map { hit -> hit.chunkId })
    // Both retrievers are asked for the whole fixed candidate pool, not for the context size.
    assertEquals(
      listOf("launch plan" to HYBRID_CANDIDATE_LIMIT, "launch plan" to HYBRID_CANDIDATE_LIMIT),
      semantic.requests,
    )
    assertEquals(
      listOf("launch plan" to HYBRID_CANDIDATE_LIMIT, "launch plan" to HYBRID_CANDIDATE_LIMIT),
      lexical.requests,
    )
    assertEquals(20, HYBRID_CANDIDATE_LIMIT)
  }

  @Test
  fun invalidLimitsFailBeforeEitherRetrieverRuns() = runTest {
    val semantic = semanticPool()
    val lexical = lexicalPool()
    val retriever = WeightedHybridRetriever(lexical, semantic)

    for (limit in listOf(0, -1, 9, Int.MAX_VALUE)) {
      val failure = runCatching { retriever.search("question", limit) }.exceptionOrNull()
      assertTrue("limit $limit must be rejected", failure is IllegalArgumentException)
    }
    assertTrue(semantic.requests.isEmpty())
    assertTrue(lexical.requests.isEmpty())
  }

  @Test
  fun aBlankQuestionIsAnEmptyResultWithoutAnyRetrieverCall() = runTest {
    val semantic = semanticPool()
    val lexical = lexicalPool()
    val retriever = WeightedHybridRetriever(lexical, semantic)

    for (question in listOf("", "   ", "\n\t")) {
      assertEquals(HybridSearchResult(emptyList(), 0, 0), retriever.search(question))
    }
    assertTrue(semantic.requests.isEmpty())
    assertTrue(lexical.requests.isEmpty())
  }

  @Test
  fun theQuestionIsPassedThroughVerbatimAndSemanticRunsFirst() = runTest {
    val calls = mutableListOf<String>()
    val semantic = RecordingSemanticRetriever(calls = calls)
    val lexical = RecordingLexicalRetriever(calls = calls)
    val retriever = WeightedHybridRetriever(lexical, semantic)
    val question = "  ¿Cuándo es la revisión del lanzamiento?  "

    retriever.search(question)

    assertEquals(listOf("semantic", "lexical"), calls)
    assertEquals(listOf(question to HYBRID_CANDIDATE_LIMIT), lexical.requests)
    assertEquals(listOf(question to HYBRID_CANDIDATE_LIMIT), semantic.requests)
  }

  @Test
  fun bothRawPoolSizesAreReportedEvenWhenTheContextIsSmaller() = runTest {
    val result = WeightedHybridRetriever(lexicalPool(), semanticPool()).search("launch", limit = 1)

    assertEquals(1, result.hits.size)
    assertEquals(20, result.lexicalCandidateCount)
    assertEquals(20, result.semanticCandidateCount)
  }

  @Test
  fun anEmptyOrAllBelowThresholdPairReturnsEmptyCountsAndNoHits() = runTest {
    val result =
      WeightedHybridRetriever(RecordingLexicalRetriever(), RecordingSemanticRetriever())
        .search("nothing indexed")

    assertEquals(HybridSearchResult(emptyList(), 0, 0), result)
    // Irrelevant pools still report their sizes so a caller can distinguish them from an empty index.
    val weak =
      WeightedHybridRetriever(
          RecordingLexicalRetriever(),
          RecordingSemanticRetriever(
            SemanticSearchResult(listOf(semanticHit(chunkId = 2, distance = 0.9)), 1, false),
          ),
        )
        .search("weak match")

    // 0.6 * (1 - 0.9) = 0.06: below the floor, so no context, but the pool size is still reported.
    assertTrue(weak.hits.isEmpty())
    assertEquals(0, weak.lexicalCandidateCount)
    assertEquals(1, weak.semanticCandidateCount)
  }

  @Test
  fun aSemanticFailureStopsBeforeTheLexicalScan() = runTest {
    val failure = IllegalStateException("embedder unavailable")
    val semantic = RecordingSemanticRetriever().apply { this.failure = failure }
    val lexical = RecordingLexicalRetriever()

    val actual = runCatching { WeightedHybridRetriever(lexical, semantic).search("question") }
      .exceptionOrNull()

    assertTrue(actual === failure)
    assertEquals(1, semantic.requests.size)
    assertTrue(lexical.requests.isEmpty())
  }

  @Test
  fun aLexicalFailurePropagatesWithoutAPartialResult() = runTest {
    val failure = IllegalStateException("storage unavailable")
    val semantic = semanticPool()
    val lexical = RecordingLexicalRetriever().apply { this.failure = failure }

    val actual = runCatching { WeightedHybridRetriever(lexical, semantic).search("question") }
      .exceptionOrNull()

    assertTrue(actual === failure)
    assertEquals(1, semantic.requests.size)
    assertEquals(1, lexical.requests.size)
  }

  @Test
  fun cancellationPropagatesUnchanged() = runTest {
    val cancellation = CancellationException("cancelled")
    val semantic = RecordingSemanticRetriever().apply { failure = cancellation }
    val lexical = RecordingLexicalRetriever()

    val actual = runCatching { WeightedHybridRetriever(lexical, semantic).search("question") }
      .exceptionOrNull()

    assertTrue(actual is CancellationException)
    assertEquals("cancelled", actual?.message)
    assertTrue(lexical.requests.isEmpty())
  }

  @Test
  fun anExhaustedSemanticCandidateBudgetDoesNotTriggerASecondAttempt() = runTest {
    val semantic =
      RecordingSemanticRetriever(
        SemanticSearchResult(
          hits = (1L..20L).map { chunkId -> semanticHit(chunkId = chunkId) },
          examinedCandidates = 50,
          candidateLimitReached = true,
        ),
      )
    val lexical = lexicalPool()

    val result = WeightedHybridRetriever(lexical, semantic).search("question", limit = 8)

    assertEquals(1, semantic.requests.size)
    assertEquals(HYBRID_CANDIDATE_LIMIT, semantic.requests.single().second)
    assertEquals(1, lexical.requests.size)
    assertEquals(8, result.hits.size)
  }

  @Test
  fun nothingIsCachedBetweenCalls() = runTest {
    val semantic = semanticPool()
    val lexical = lexicalPool()
    val retriever = WeightedHybridRetriever(lexical, semantic)

    val first = retriever.search("launch plan")
    semantic.result = SemanticSearchResult(emptyList(), 0, false)
    lexical.result = LexicalSearchResult(emptyList(), 0)
    val second = retriever.search("launch plan")

    assertEquals(2, semantic.requests.size)
    assertEquals(2, lexical.requests.size)
    assertTrue(first.hits.isNotEmpty())
    assertTrue(second.hits.isEmpty())
    assertEquals(0, second.semanticCandidateCount)
    assertEquals(0, second.lexicalCandidateCount)
  }

  private fun semanticPool() =
    RecordingSemanticRetriever(
      SemanticSearchResult(
        hits = (1L..20L).map { chunkId -> semanticHit(chunkId = chunkId, distance = 0.0) },
        examinedCandidates = 20,
        candidateLimitReached = false,
      ),
    )

  private fun lexicalPool() =
    RecordingLexicalRetriever(
      LexicalSearchResult(
        hits = (1L..20L).map { chunkId -> lexicalHit(chunkId = chunkId, score = 21.0 - chunkId) },
        scoredChunkCount = 20,
      ),
    )
}
