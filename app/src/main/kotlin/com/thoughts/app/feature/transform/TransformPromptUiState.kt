package com.thoughts.app.feature.transform

import com.thoughts.app.domain.ai.SummaryFailure

/** Lifecycle of the summarize prompt screen. */
enum class TransformPromptPhase {
  /** Loading source notes and creating the AI job. */
  PREPARING,
  /** A map group of a long selection is being summarized. */
  SUMMARIZING_PART,
  /** The final, streamed synthesis is running. */
  WRITING_FINAL,
  /** The stream finished and the preview is editable. */
  COMPLETED,
  /** The edited preview was saved as a Generated Note. */
  SAVED,
  /** The user stopped the stream or left the screen. */
  CANCELLED,
  /** The engine or generation failed. */
  FAILED,
  /** The route carries a preset this slice does not implement. */
  UNSUPPORTED_PRESET,
  /** No active, non-blank source note remains. */
  EMPTY_SOURCES,
}

/** Why an empty-sources prompt has nothing to summarize. */
enum class EmptySourcesReason {
  /** The selected ids no longer exist or were deleted. */
  MISSING,

  /** The selected notes exist but every body is blank. */
  NO_CONTENT,
}

/**
 * Immutable presentation state for the result screen.
 *
 * [draftMarkdown] is the only source of truth for the preview; streamed deltas, user edits and the
 * saved body all flow through it. Derived flags keep the dock and field state in one place so the
 * composable stays stateless.
 */
data class TransformPromptUiState(
  val phase: TransformPromptPhase = TransformPromptPhase.PREPARING,
  val sourceCount: Int = 0,
  val preset: TransformPreset = TransformPreset.DEFAULT,
  val draftMarkdown: String = "",
  val completedParts: Int = 0,
  val totalParts: Int = 0,
  val failure: SummaryFailure? = null,
  val emptyReason: EmptySourcesReason? = null,
  val savedNoteId: Long? = null,
  val saveInProgress: Boolean = false,
) {
  val isStreaming: Boolean
    get() =
      phase == TransformPromptPhase.PREPARING ||
        phase == TransformPromptPhase.SUMMARIZING_PART ||
        phase == TransformPromptPhase.WRITING_FINAL

  /** The preview becomes editable only after a completed stream. */
  val isEditable: Boolean
    get() = phase == TransformPromptPhase.COMPLETED

  val canSave: Boolean
    get() = phase == TransformPromptPhase.COMPLETED && draftMarkdown.isNotBlank() && !saveInProgress

  val canStop: Boolean
    get() =
      phase == TransformPromptPhase.SUMMARIZING_PART ||
        phase == TransformPromptPhase.WRITING_FINAL ||
        phase == TransformPromptPhase.PREPARING

  val canRetry: Boolean
    get() = phase == TransformPromptPhase.CANCELLED || phase == TransformPromptPhase.FAILED

  val showOpenSetup: Boolean
    get() = phase == TransformPromptPhase.FAILED && failure == SummaryFailure.MODEL_UNAVAILABLE

  val isSaved: Boolean
    get() = phase == TransformPromptPhase.SAVED

  /** Renders the preview for every state that may carry generated text. */
  val showsPreview: Boolean
    get() =
      isStreaming ||
        phase == TransformPromptPhase.COMPLETED ||
        phase == TransformPromptPhase.SAVED ||
        phase == TransformPromptPhase.CANCELLED ||
        phase == TransformPromptPhase.FAILED
}
