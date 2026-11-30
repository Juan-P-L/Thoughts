package com.thoughts.app.ai.retrieval

import java.util.concurrent.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class Bm25LexicalScorerTest {
  private val scorer = Bm25LexicalScorer()

  @Test fun handCalculatedTwoDocumentBodyScore() {
    // N=2, df=1, avgL=1.5, tf=2: ln(2)*4.4/3.5.
    val result = scorer.score(listOf("alpha"), listOf(lexicalDocument(body = "alpha alpha"), lexicalDocument(2, "beta")), 8)
    assertEquals(0.8713850269896455, result.hits.single().score, 1e-9)
    assertEquals(2, result.scoredChunkCount)
  }

  @Test fun unionDocumentFrequencyCountsOnceAndIncludesEmptyFilteredDocuments() {
    // N=3, df=1 (title + repeated body count once), avgL=1; ln(8/3)*(4.4/4.1+2).
    val result = scorer.score(listOf("alpha"), listOf(lexicalDocument(body = "alpha alpha", title = "alpha alpha"),
      lexicalDocument(2, "beta"), lexicalDocument(3, "the y")), 8)
    assertEquals(3.014255753157988, result.hits.single().score, 1e-9)
    assertEquals(3, result.scoredChunkCount)
  }

  @Test fun titleContributionIsBinaryAndIndependentOfBodyLength() {
    val short = lexicalDocument(body = "pear", title = "alpha alpha")
    val long = lexicalDocument(2, "pear ".repeat(30), "alpha")
    val result = scorer.score(listOf("alpha"), listOf(short, long), 8)
    assertEquals(result.hits[0].score, result.hits[1].score, 1e-9)
    assertEquals(2 * kotlin.math.ln(1.2), result.hits[0].score, 1e-9)
    assertEquals(listOf(1L, 2L), result.hits.map { it.chunkId })
  }

  @Test fun lengthNormalizationPrefersTheShorterOtherwiseEqualBody() {
    val result = scorer.score(listOf("alpha"), listOf(lexicalDocument(body = "alpha"), lexicalDocument(2, "alpha beta beta beta beta")), 8)
    assertEquals(1L, result.hits.first().chunkId)
    assertEquals(0.2506921405916876, result.hits.first().score, 1e-9)
  }

  @Test fun bodyTermFrequencySaturates() {
    val result = scorer.score(listOf("alpha"), listOf(lexicalDocument(body = "alpha beta beta beta"), lexicalDocument(2, "alpha alpha beta beta")), 8)
    val single = result.hits.single { it.chunkId == 1L }.score
    val twice = result.hits.single { it.chunkId == 2L }.score
    assertTrue(twice > single)
    assertTrue(twice < single * 2)
  }

  @Test fun repeatedQueryTokensAndInputOrderDoNotChangeScores() {
    val corpus = listOf(lexicalDocument(3, "beta alpha"), lexicalDocument(1, "alpha beta"))
    assertEquals(scorer.score(listOf("alpha", "beta"), corpus, 8),
      scorer.score(listOf("beta", "alpha", "alpha"), corpus.reversed(), 8))
  }

  @Test fun tiesDuplicatesLimitsAndMultipleChunksOfOneNoteAreDeterministic() {
    val corpus = listOf(lexicalDocument(4, noteId = 7), lexicalDocument(2, noteId = 7), lexicalDocument(1), lexicalDocument(1))
    val result = scorer.score(listOf("alpha"), corpus, 2)
    assertEquals(3, result.scoredChunkCount)
    assertEquals(listOf(1L, 2L), result.hits.map { it.chunkId })
    assertEquals(listOf(2L, 4L), scorer.score(listOf("alpha"), corpus, 8).hits.filter { it.noteId == 7L }.map { it.chunkId })
  }

  @Test fun noMatchPrefixAndEmptyInputsProduceNoHitsOrNonfiniteScores() {
    val corpus = listOf(lexicalDocument(body = "maria", title = "the"), lexicalDocument(2, "the y"))
    listOf(listOf("mar"), listOf("quasar"), emptyList()).forEach {
      assertTrue(scorer.score(it, corpus, 8).hits.isEmpty())
    }
    assertEquals(0, scorer.score(listOf("alpha"), emptyList(), 8).scoredChunkCount)
  }

  @Test fun scoringChecksCancellationDuringTheCorpusPass() {
    val cancellation = CancellationException("cancel during scoring")
    var checks = 0
    val thrown = runCatching {
      scorer.score(listOf("alpha"), (1L..20).map { lexicalDocument(it) }, 8) {
        if (++checks == 10) throw cancellation
      }
    }.exceptionOrNull()
    assertSame(cancellation, thrown)
  }
}
