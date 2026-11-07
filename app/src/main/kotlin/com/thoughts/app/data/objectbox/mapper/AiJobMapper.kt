package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.AiJobEntity
import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiScope

fun AiJob.toEntity(): AiJobEntity = AiJobEntity(
  id = id,
  action = action.name,
  scope = scope.name,
  sourceNoteIds = sourceNoteIds.toLongArray(),
  presetId = presetId,
  userPrompt = userPrompt,
  llmModelVersion = llmModelVersion,
  embeddingModelVersion = embeddingModelVersion,
  promptTemplateVersion = promptTemplateVersion,
  createdAt = createdAt,
  state = state.name,
  error = error,
)

fun AiJobEntity.toDomain(): AiJob = AiJob(
  id = id,
  action = AiAction.valueOf(action),
  scope = AiScope.valueOf(scope),
  sourceNoteIds = sourceNoteIds.toList(),
  presetId = presetId,
  userPrompt = userPrompt,
  llmModelVersion = llmModelVersion,
  embeddingModelVersion = embeddingModelVersion,
  promptTemplateVersion = promptTemplateVersion,
  createdAt = createdAt,
  state = AiJobState.valueOf(state),
  error = error,
)
