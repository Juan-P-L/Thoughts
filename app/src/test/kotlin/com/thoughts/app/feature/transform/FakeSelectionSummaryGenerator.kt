package com.thoughts.app.feature.transform

import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Test-controlled summary stream.
 *
 * Events are pushed through an unlimited channel so a test can hold the session in a streaming
 * state, emit deltas on demand and then complete or fail it. Closing the channel ends the flow.
 */
class FakeSelectionSummaryGenerator : SelectionSummaryGenerator {
  private val channel = Channel<SummaryEvent>(Channel.UNLIMITED)

  val requests: MutableList<SummaryRequest> = mutableListOf()

  override fun generate(request: SummaryRequest): Flow<SummaryEvent> = flow {
    requests += request
    for (event in channel) {
      emit(event)
    }
  }

  fun send(event: SummaryEvent) {
    channel.trySend(event)
  }

  fun fail(error: Throwable) {
    channel.close(error)
  }

  /** Ends the flow normally without a [SummaryEvent.Completed]. */
  fun finish() {
    channel.close()
  }
}
