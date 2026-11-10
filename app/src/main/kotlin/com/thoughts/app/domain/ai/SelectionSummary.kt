package com.thoughts.app.domain.ai

import kotlinx.coroutines.flow.Flow

/** Version stamped on every AI job and result produced by the summary prompt templates. */
const val SUMMARY_PROMPT_TEMPLATE_VERSION = "summary-v1"

/** One note snapshot handed to the generator. Blank bodies are filtered before generation. */
data class SummarySource(
  val noteId: Long,
  val title: String,
  val bodyMarkdown: String,
)

/** One summarize request. [language] is a BCP-47 language code such as `en` or `es`. */
data class SummaryRequest(val sources: List<SummarySource>, val language: String)

/** Progress phases of a summary generation, including the map stages of a long selection. */
enum class SummaryPhase {
  PREPARING,
  SUMMARIZING_PART,
  WRITING_FINAL,
}

/** Non-content failure reasons; the UI localizes them. */
enum class SummaryFailure {
  NO_CONTENT,
  MODEL_UNAVAILABLE,
  GENERATION_FAILED,
}

/** Streaming events emitted by [SelectionSummaryGenerator.generate]. */
sealed interface SummaryEvent {
  /** A phase change. [completed]/[total] are meaningful for [SummaryPhase.SUMMARIZING_PART]. */
  data class Stage(
    val phase: SummaryPhase,
    val completed: Int = 0,
    val total: Int = 0,
  ) : SummaryEvent

  /** A text delta of the final stream. Map passes are never streamed. */
  data class Delta(val text: String) : SummaryEvent

  /**
   * The final Markdown result. [firstTokenMillis] is measured from `generate()` start to the first
   * delta of the final stream, so a single pass includes model load time. [elapsedMillis] is the
   * whole generation, including map stages.
   */
  data class Completed(
    val markdown: String,
    val firstTokenMillis: Long,
    val elapsedMillis: Long,
  ) : SummaryEvent

  /** Generation stopped without a result. No AI Result may be written. */
  data class Failed(val reason: SummaryFailure) : SummaryEvent
}

/** Domain port for the summarize action; the implementation lives in `ai/summarization`. */
interface SelectionSummaryGenerator {
  fun generate(request: SummaryRequest): Flow<SummaryEvent>
}
