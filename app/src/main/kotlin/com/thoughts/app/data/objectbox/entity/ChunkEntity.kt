package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class ChunkEntity(
  @Id var id: Long = 0,
  @Index var noteId: Long = 0,
  var ordinal: Int = 0,
  var text: String = "",
  var startOffset: Int = 0,
  var endOffset: Int = 0,
  var contentHash: String = "",
  var indexVersion: Int = 1,
)
