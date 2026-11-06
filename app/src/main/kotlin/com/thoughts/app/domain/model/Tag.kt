package com.thoughts.app.domain.model

/**
 * A free-form label attached to notes. Tag names are unique case-insensitively per device.
 */
data class Tag(
  val id: Long = 0,
  val name: String,
  val createdAt: Long,
)
