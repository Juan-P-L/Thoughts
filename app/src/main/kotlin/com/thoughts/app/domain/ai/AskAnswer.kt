package com.thoughts.app.domain.ai

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** One execution snapshot; deliberately contains no earlier exchanges or persistence identifier. */
data class AskRequest(val question: String, val language: String)

enum class AskStage { RETRIEVING, GENERATING }
enum class AskFailure { UNAVAILABLE, GENERATION, RETRIEVAL, REQUEST_TOO_LONG }

sealed interface AskEvent {
  data class Stage(val stage: AskStage) : AskEvent
  data class Delta(val text: String) : AskEvent
  data class Completed(val markdown: String, val sources: List<AskSource> = emptyList()) : AskEvent
  data class Failed(val reason: AskFailure) : AskEvent
}

/** App-owned context snapshot. Sources identify supplied evidence, not verified model citations. */
data class AskSource(
  val noteId: Long,
  val title: String,
  val chunkIds: List<Long>,
  val excerpt: String,
)

/** Cold cancellable stream. Collectors own its lifetime and discard partial output on cancellation. */
fun interface AskAnswerGenerator {
  fun generate(request: AskRequest): Flow<AskEvent>
}

/** Grounded answering is a separate feature; production must never substitute demonstration text. */
object UnavailableAskAnswerGenerator : AskAnswerGenerator {
  override fun generate(request: AskRequest): Flow<AskEvent> =
    flowOf(AskEvent.Failed(AskFailure.UNAVAILABLE))
}
