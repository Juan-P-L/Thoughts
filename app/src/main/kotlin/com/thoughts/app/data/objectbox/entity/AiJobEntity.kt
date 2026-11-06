package com.thoughts.app.data.objectbox.entity

import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiScope
import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id

@Entity
data class AiJobEntity(
  @Id var id: Long = 0,
  var action: String = AiAction.SUMMARIZE.name,
  var scope: String = AiScope.SELECTION.name,
  /** ObjectBox has no List property; the domain mapper converts this to List<Long>. */
  var sourceNoteIds: LongArray = LongArray(0),
  var presetId: String? = null,
  var userPrompt: String? = null,
  var llmModelVersion: String? = null,
  var embeddingModelVersion: String? = null,
  var promptTemplateVersion: String? = null,
  var createdAt: Long = 0,
  var state: String = AiJobState.QUEUED.name,
  var error: String? = null,
)
