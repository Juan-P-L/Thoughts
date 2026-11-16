package com.thoughts.app.domain.model

/** Current persisted chunk format, shared by its producer and storage readers. */
const val CURRENT_CHUNK_VERSION = 1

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
