package com.thoughts.app.domain.model

enum class AiAction {
  SUMMARIZE,
  PRESET,
  GENERATE,
  ASK,
}

enum class AiScope {
  SELECTION,
  LIBRARY,
}

enum class AiJobState {
  QUEUED,
  RETRIEVING,
  GENERATING,
  STREAMING,
  COMPLETED,
  CANCELLED,
  FAILED,
}

/**
 * One user-triggered AI operation. [sourceNoteIds] is a snapshot of the notes the job was started
 * with; later edits do not change a running job.
 */
data class AiJob(
  val id: Long = 0,
  val action: AiAction,
  val scope: AiScope,
  val sourceNoteIds: List<Long> = emptyList(),
  val presetId: String? = null,
  val userPrompt: String? = null,
  val llmModelVersion: String? = null,
  val embeddingModelVersion: String? = null,
  val promptTemplateVersion: String? = null,
  val createdAt: Long,
  val state: AiJobState,
  val error: String? = null,
)
