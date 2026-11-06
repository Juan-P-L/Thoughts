package com.thoughts.app.domain.model

/**
 * A reference from an [AiResult] to the note and optional chunk that supported it.
 *
 * [noteTitleSnapshot] keeps provenance readable even if the source note is later deleted.
 */
data class AiSource(
  val id: Long = 0,
  val resultId: Long,
  val noteId: Long,
  val chunkId: Long? = null,
  val rank: Int,
  val excerpt: String,
  val noteTitleSnapshot: String,
)
