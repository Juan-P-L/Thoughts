package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class AiResultEntity(
  @Id var id: Long = 0,
  @Index var jobId: Long = 0,
  var contentMarkdown: String = "",
  var createdAt: Long = 0,
  var savedNoteId: Long? = null,
  var completedAt: Long? = null,
)
