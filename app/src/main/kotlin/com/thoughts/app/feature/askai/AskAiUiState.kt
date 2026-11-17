package com.thoughts.app.feature.askai

import com.thoughts.app.domain.ai.AskFailure
import com.thoughts.app.domain.ai.AskSource

enum class AskPhase { IDLE, RETRIEVING, GENERATING, ANSWERED, CANCELLED, FAILED }

data class AskAiUiState(
  val composer: String = "",
  val question: String = "",
  val answer: String = "",
  val language: String? = null,
  val phase: AskPhase = AskPhase.IDLE,
  val failure: AskFailure? = null,
  val sources: List<AskSource> = emptyList(),
  val sourcesExpanded: Boolean = false,
  val sourceUnavailable: Boolean = false,
) {
  val isRunning: Boolean get() = phase == AskPhase.RETRIEVING || phase == AskPhase.GENERATING
}
