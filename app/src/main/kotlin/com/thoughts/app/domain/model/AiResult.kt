package com.thoughts.app.domain.model

/**
 * The output of an [AiJob]. An AI Result is not a [Note] until the user saves it, at which point
 * [savedNoteId] points at the Generated Note.
 */
data class AiResult(
  val id: Long = 0,
  val jobId: Long,
  val contentMarkdown: String,
  val createdAt: Long,
  val savedNoteId: Long? = null,
  val completedAt: Long? = null,
)
