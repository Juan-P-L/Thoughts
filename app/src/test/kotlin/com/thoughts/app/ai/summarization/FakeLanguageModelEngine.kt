package com.thoughts.app.ai.summarization

import com.thoughts.app.domain.inference.LanguageModelRequest
import com.thoughts.app.domain.inference.LlmEngine
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Scriptable [LlmEngine].
 *
 * [respond] receives the request and its zero-based call index so a map-reduce test can answer the
 * map prompts differently from the final synthesis. [failOn] forces an exception for a chosen call.
 */
class FakeLanguageModelEngine : LlmEngine {
  val requests: MutableList<LanguageModelRequest> = mutableListOf()

  var respond: (LanguageModelRequest, Int) -> List<String> = { _, _ -> emptyList() }
  var failOn: ((LanguageModelRequest, Int) -> Throwable)? = null
  var cancelAfter: Int? = null

  private var callIndex = 0

  override fun generate(request: LanguageModelRequest): Flow<String> = flow {
    val index = callIndex++
    requests += request
    failOn?.invoke(request, index)?.let { throw it }
    respond(request, index).forEach { emit(it) }
    if (cancelAfter == index) {
      awaitCancellation()
    }
  }
}

/** Collects metrics in memory so generator tests can assert counts without Android logging. */
class FakeSummaryMetricsLogger : SummaryMetricsLogger {
  val records: MutableList<Record> = mutableListOf()

  override fun recordSummary(
    firstTokenMillis: Long,
    elapsedMillis: Long,
    sourceCount: Int,
    mapSteps: Int,
  ) {
    records += Record(firstTokenMillis, elapsedMillis, sourceCount, mapSteps)
  }

  data class Record(
    val firstTokenMillis: Long,
    val elapsedMillis: Long,
    val sourceCount: Int,
    val mapSteps: Int,
  )
}
