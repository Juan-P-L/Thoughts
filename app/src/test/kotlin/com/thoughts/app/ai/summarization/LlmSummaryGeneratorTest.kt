package com.thoughts.app.ai.summarization

import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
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

  private fun source(id: Long, title: String, body: String) =
    SummarySource(noteId = id, title = title, bodyMarkdown = body)

  @Test
  fun shortSelectionStreamsDeltasAndCompletes() = runTest {
    engine.respond = { _, _ -> listOf("Hello", " world") }
    val events =
      generator
        .generate(
          SummaryRequest(
            sources = listOf(source(1, "Alpha", "Short body")),
            language = "en",
          ),
        )
        .toList()

    assertEquals(SummaryPhase.PREPARING, (events.first() as SummaryEvent.Stage).phase)
    val writing = events.filterIsInstance<SummaryEvent.Stage>().first { it.phase == SummaryPhase.WRITING_FINAL }
    assertTrue(writing.completed == 0)
    assertEquals(listOf("Hello", " world"), events.filterIsInstance<SummaryEvent.Delta>().map { it.text })

    val completed = events.filterIsInstance<SummaryEvent.Completed>().single()
    assertEquals("Hello world", completed.markdown)
    assertTrue(completed.firstTokenMillis >= 0)
    assertTrue(completed.elapsedMillis >= completed.firstTokenMillis)
    assertEquals(1, metrics.records.size)
    assertEquals(1, metrics.records.single().sourceCount)
    assertEquals(0, metrics.records.single().mapSteps)
  }

  @Test
  fun longSelectionRunsMapPartsThenStreamsOnlyTheFinalSynthesis() = runTest {
    engine.respond = { request, _ ->
      if (request.prompt.contains("final summary")) listOf("Final", " summary") else listOf("part")
    }
    val bigBody = "alpha beta gamma delta ".repeat(400)
    val events =
      generator
        .generate(
          SummaryRequest(
            sources = listOf(source(1, "Big one", bigBody), source(2, "Big two", bigBody)),
            language = "en",
          ),
        )
        .toList()

    val parts = events.filterIsInstance<SummaryEvent.Stage>().filter { it.phase == SummaryPhase.SUMMARIZING_PART }
    assertTrue(parts.isNotEmpty())
    assertTrue(parts.all { it.total == parts.size })
    assertEquals((1..parts.size).toList(), parts.map { it.completed })

    val completed = events.filterIsInstance<SummaryEvent.Completed>().single()
    assertEquals("Final summary", completed.markdown)
    assertEquals(2, metrics.records.single().sourceCount)
    assertTrue(metrics.records.single().mapSteps > 0)
    assertEquals(2, events.filterIsInstance<SummaryEvent.Delta>().size)
  }

  @Test
  fun unavailableEngineMapsToModelUnavailable() = runTest {
    engine.failOn = { _, _ -> LlmUnavailableException("missing") }
    val events =
      generator
        .generate(SummaryRequest(listOf(source(1, "A", "Body")), "en"))
        .toList()

    assertEquals(
      SummaryFailure.MODEL_UNAVAILABLE,
      events.filterIsInstance<SummaryEvent.Failed>().single().reason,
    )
    assertTrue(events.none { it is SummaryEvent.Completed })
  }

  @Test
  fun genericEngineErrorMapsToGenerationFailed() = runTest {
    engine.failOn = { _, _ -> IllegalStateException("boom") }
    val events =
      generator
        .generate(SummaryRequest(listOf(source(1, "A", "Body")), "en"))
        .toList()

    assertEquals(
      SummaryFailure.GENERATION_FAILED,
      events.filterIsInstance<SummaryEvent.Failed>().single().reason,
    )
  }

  @Test
  fun cancellationStopsTheStreamWithNoCompletedEvent() = runTest {
    engine.respond = { _, _ -> listOf("a") }
    engine.cancelAfter = 0
    val events =
      generator
        .generate(SummaryRequest(listOf(source(1, "A", "Body")), "en"))
        .take(3)
        .toList()

    assertEquals(3, events.size)
    assertFalse(events.any { it is SummaryEvent.Completed })
  }

  @Test
  fun blankSourcesProduceNoContentWithoutCallingTheEngine() = runTest {
    val events =
      generator
        .generate(SummaryRequest(listOf(source(1, "A", "   ")), "en"))
        .toList()

    assertEquals(
      SummaryFailure.NO_CONTENT,
      events.filterIsInstance<SummaryEvent.Failed>().single().reason,
    )
    assertTrue(engine.requests.isEmpty())
  }
}
