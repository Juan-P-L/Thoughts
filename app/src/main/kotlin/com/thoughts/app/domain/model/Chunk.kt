package com.thoughts.app.domain.model

/**
 * A contiguous fragment of a note used for retrieval. Chunks are disposable and rebuilt from the
 * note; [contentHash] and [indexVersion] make stale index data detectable.
 */
data class Chunk(
  val id: Long = 0,
  val noteId: Long,
  val ordinal: Int,
  val text: String,
  val startOffset: Int,
  val endOffset: Int,
  val contentHash: String,
  val indexVersion: Int,
)
