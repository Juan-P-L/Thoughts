package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class AiSourceEntity(
  @Id var id: Long = 0,
  @Index var resultId: Long = 0,
  var noteId: Long = 0,
  var chunkId: Long? = null,
  var rank: Int = 0,
  var excerpt: String = "",
  var noteTitleSnapshot: String = "",
)
