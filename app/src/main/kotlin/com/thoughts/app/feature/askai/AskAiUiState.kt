package com.thoughts.app.feature.askai

import com.thoughts.app.domain.ai.AskFailure

enum class AskPhase { IDLE, RETRIEVING, GENERATING, ANSWERED, CANCELLED, FAILED }

data class AskAiUiState(
  val composer: String = "",
  val question: String = "",
  val answer: String = "",
  val language: String? = null,
  val phase: AskPhase = AskPhase.IDLE,
  val failure: AskFailure? = null,
) {
  val isRunning: Boolean get() = phase == AskPhase.RETRIEVING || phase == AskPhase.GENERATING
}
