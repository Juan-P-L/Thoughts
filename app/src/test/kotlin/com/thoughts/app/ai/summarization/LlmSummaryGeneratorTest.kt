package com.thoughts.app.ai.summarization

import com.thoughts.app.ai.prompting.SummaryPrompt
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.domain.ai.SummarySource
import com.thoughts.app.domain.inference.LlmUnavailableException
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmSummaryGeneratorTest {
  private val engine = FakeLanguageModelEngine()
  private val metrics = FakeSummaryMetricsLogger()
  private val generator = LlmSummaryGenerator(engine, metrics)

  @Test
  fun executionLanguageReachesEverySourceMapReduceAndFinalPromptInBothDirections() = runTest {
    for (language in listOf("en", "es")) {
      val localEngine = FakeLanguageModelEngine()
      localEngine.respond = { request, _ ->
        listOf(if (request.maxOutputTokens == SummaryPrompt.MAP_OUTPUT_TOKENS)
          "SAME_SOURCE ".repeat(50) else "Same valid result")
      }
      val events = LlmSummaryGenerator(localEngine, FakeSummaryMetricsLogger()).generate(
        SummaryRequest(listOf(SummarySource(1, "Long", "SAME_SOURCE fact. ".repeat(9_000)),
          SummarySource(2, "Short", "Short supported fact")), language),
      ).toList()
      assertEquals(1, events.filterIsInstance<SummaryEvent.Completed>().size)
      assertTrue(localEngine.requests.any { it.prompt.startsWith("Condense") })
      assertTrue(localEngine.requests.any { it.maxOutputTokens == SummaryPrompt.MAP_OUTPUT_TOKENS })
      assertEquals(2, localEngine.requests.count { it.maxOutputTokens == SummaryPrompt.OUTPUT_RESERVE_TOKENS })
      assertTrue(localEngine.requests.all { it.systemInstruction.contains("Reply in $language") })
    }
  }
  @Test
  fun singleSourcePreservesLiveDeltasAndCompletesExactlyTheStream() = runTest {
    engine.respond = { _, _ -> listOf("Hello", " world") }
    val events = generator.generate(SummaryRequest(listOf(SummarySource(1, "A", "Body")), "en")).toList()
    assertEquals(listOf("Hello", " world"), events.filterIsInstance<SummaryEvent.Delta>().map { it.text })
    assertEquals("Hello world", events.filterIsInstance<SummaryEvent.Completed>().single().markdown)
    assertEquals(1, engine.requests.size)
    assertEquals(1, metrics.records.single().sourceCount)
    assertEquals(0, metrics.records.single().mapSteps)
    assertTrue(metrics.records.single().firstTokenMillis >= 0)
    assertTrue(metrics.records.single().elapsedMillis >= metrics.records.single().firstTokenMillis)
  }

  @Test
  fun relatedAndUnrelatedBilingualCasesNeverShareAnEngineInput() = runTest {
    for (fixture in SummaryFixtures.cases) {
      val localEngine = FakeLanguageModelEngine()
      val localMetrics = FakeSummaryMetricsLogger()
      localEngine.respond = { request, _ ->
        val matches = fixture.sources.indices.filter { request.prompt.contains(fixture.facts[it].substringBefore(':')) }
        assertEquals(fixture.name, 1, matches.size)
        listOf(fixture.facts[matches.single()])
      }
      val events = LlmSummaryGenerator(localEngine, localMetrics)
        .generate(SummaryRequest(fixture.sources, fixture.language)).toList()
      val completed = events.filterIsInstance<SummaryEvent.Completed>().single()
      val sections = fixture.sources.indices.map { index ->
        SummaryFixtures.heading(index, fixture.sources[index], fixture.language) + "\n\n" + fixture.facts[index]
      }
      assertEquals(sections.joinToString("\n\n"), completed.markdown)
      assertEquals(completed.markdown, events.filterIsInstance<SummaryEvent.Delta>().joinToString("") { it.text })
      assertEquals(2, localEngine.requests.size)
      assertTrue(localEngine.requests.all { it.systemInstruction.contains("Reply in " + fixture.language) })
      assertEquals(1, localMetrics.records.size)
      assertEquals(2, localMetrics.records.single().sourceCount)
    }
  }

  @Test
  fun longMixedSourcesMapAndReduceOnlyWithinTheCurrentSourceAndStayBounded() = runTest {
    engine.respond = { request, _ ->
      val alpha = request.prompt.contains("ALPHA_ONLY")
      val beta = request.prompt.contains("BETA_ONLY")
      assertTrue(alpha xor beta)
      if (request.maxOutputTokens == SummaryPrompt.MAP_OUTPUT_TOKENS) {
        listOf((if (alpha) "ALPHA_ONLY " else "BETA_ONLY ").repeat(50))
      } else {
        listOf(if (alpha) "ALPHA_ONLY final fact 17" else "BETA_ONLY final fact 29")
      }
    }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "Alpha", "ALPHA_ONLY fact 17. ".repeat(9_000)),
      SummarySource(2, "Beta", "BETA_ONLY fact 29."),
    ), "es")).toList()
    val completed = events.filterIsInstance<SummaryEvent.Completed>().single()
    assertTrue(completed.markdown.contains("## 1. Alpha\n\nALPHA_ONLY final fact 17"))
    assertTrue(completed.markdown.contains("## 2. Beta\n\nBETA_ONLY final fact 29"))
    assertEquals(completed.markdown, events.filterIsInstance<SummaryEvent.Delta>().joinToString("") { it.text })
    assertTrue(engine.requests.any { it.prompt.startsWith("Condense") })
    assertTrue(engine.requests.all {
      SummaryPrompt.estimateTokens(it.systemInstruction) + SummaryPrompt.estimateTokens(it.prompt) +
        it.maxOutputTokens <= 2_048
    })
    assertTrue(engine.requests.all { it.systemInstruction.contains("Reply in es") })
    assertEquals(engine.requests.count { it.maxOutputTokens == SummaryPrompt.MAP_OUTPUT_TOKENS },
      metrics.records.single().mapSteps)
    assertEquals(2, metrics.records.single().sourceCount)
  }

  @Test
  fun noNewlineProseStreamsBeforeModelCompletionAndCancellationPreventsNextSource() = runTest {
    engine.respond = { _, _ -> listOf("Hello", " world") }
    engine.cancelAfter = 0
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "First", "A"), SummarySource(2, "Second", "B"),
    ), "en")).take(3).toList()
    assertEquals("## 1. First\n\nHello", (events.last() as SummaryEvent.Delta).text)
    assertEquals(1, engine.requests.size)
    assertTrue(metrics.records.isEmpty())
    assertFalse(events.any { it is SummaryEvent.Completed })
  }

  @Test
  fun laterSourceFailureNeverCompletesAnEarlierOnlyResult() = runTest {
    engine.respond = { _, index ->
      if (index == 1) throw IllegalStateException("later source failed")
      listOf("First source body")
    }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "First", "A"), SummarySource(2, "Second", "B"),
    ), "en")).toList()
    assertTrue(events.any { it is SummaryEvent.Delta })
    assertEquals(SummaryFailure.GENERATION_FAILED, events.filterIsInstance<SummaryEvent.Failed>().single().reason)
    assertFalse(events.any { it is SummaryEvent.Completed })
    assertTrue(metrics.records.isEmpty())
  }

  @Test
  fun oversizedIntermediateOutputFailsWithoutSendingOrDroppingOtherParts() = runTest {
    engine.respond = { _, _ -> listOf("x".repeat(641)) }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "Big", "word ".repeat(3_000)), SummarySource(2, "Next", "untouched"),
    ), "en")).toList()
    assertEquals(1, engine.requests.size)
    assertEquals(SummaryFailure.GENERATION_FAILED, events.filterIsInstance<SummaryEvent.Failed>().single().reason)
    assertFalse(events.any { it is SummaryEvent.Completed })
  }

  @Test
  fun emptyFinalOutputDoesNotCreateAnEmptySourceSection() = runTest {
    engine.respond = { _, _ -> listOf(" \n  ") }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "A", "body"), SummarySource(2, "B", "body"),
    ), "en")).toList()
    assertTrue(events.none { it is SummaryEvent.Delta || it is SummaryEvent.Completed })
    assertEquals(SummaryFailure.GENERATION_FAILED, events.filterIsInstance<SummaryEvent.Failed>().single().reason)
  }

  @Test
  fun unavailableEngineMapsToModelUnavailable() = runTest {
    engine.failOn = { _, _ -> LlmUnavailableException("missing") }
    val events = generator.generate(SummaryRequest(listOf(SummarySource(1, "A", "Body")), "en")).toList()
    assertEquals(SummaryFailure.MODEL_UNAVAILABLE, events.filterIsInstance<SummaryEvent.Failed>().single().reason)
    assertTrue(events.none { it is SummaryEvent.Completed })
  }

  @Test
  fun defensiveBlankFilteringCountsOnlyRetainedSources() = runTest {
    engine.respond = { _, _ -> listOf("Valid") }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "Blank", " "), SummarySource(2, "A", "Body"),
    ), "en")).toList()
    assertEquals("Valid", events.filterIsInstance<SummaryEvent.Completed>().single().markdown)
    assertEquals(1, metrics.records.single().sourceCount)
    val empty = generator.generate(SummaryRequest(listOf(SummarySource(3, "Blank", " ")), "en")).toList()
    assertEquals(SummaryFailure.NO_CONTENT, empty.filterIsInstance<SummaryEvent.Failed>().single().reason)
    assertEquals(1, engine.requests.size)
  }

  @Test
  fun hugeTitlesAreBoundedWithoutDroppingTheBody() = runTest {
    engine.respond = { _, _ -> listOf("kept") }
    val marker = "BODY_FACT_41"
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "# Very long ".repeat(3_000), marker),
      SummarySource(2, "Other", "OTHER_FACT_52"),
    ), "en")).toList()
    assertTrue(engine.requests.first().prompt.contains(marker))
    assertTrue(engine.requests.first().prompt.length < 1_000)
    assertEquals(1, events.filterIsInstance<SummaryEvent.Completed>().size)
  }

  @Test
  fun cancellationDuringMapDoesNotStartTheNextSegmentOrSource() = runTest {
    engine.respond = { _, _ -> listOf("part") }
    val events = generator.generate(SummaryRequest(listOf(
      SummarySource(1, "Long", "segment ".repeat(3_000)),
      SummarySource(2, "Later", "untouched"),
    ), "en")).take(3).toList()
    assertEquals(1, engine.requests.size)
    assertTrue(events.none { it is SummaryEvent.Delta || it is SummaryEvent.Completed })
    assertTrue(metrics.records.isEmpty())
  }

  @Test
  fun aggregateOutputDoesNotTruncateLaterSources() = runTest {
    engine.respond = { request, _ ->
      listOf("Result " + request.prompt.substringAfter("Note: ").substringBefore('\n') +
        " " + "x".repeat(1_000))
    }
    val sources = (1L..10L).map { SummarySource(it, "Source " + it, "Fact " + it) }
    val events = generator.generate(SummaryRequest(sources, "en")).toList()
    val complete = events.filterIsInstance<SummaryEvent.Completed>().single()
    assertEquals(10, engine.requests.size)
    assertEquals(10, Regex("(?m)^## ").findAll(complete.markdown).count())
    assertTrue(complete.markdown.contains("## 10. Source 10\n\nResult Source 10"))
    assertTrue(complete.markdown.length > 10_000)
    assertEquals(complete.markdown, events.filterIsInstance<SummaryEvent.Delta>().joinToString("") { it.text })
    assertEquals(10, metrics.records.single().sourceCount)
  }
}
