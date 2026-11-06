package com.thoughts.app.data.objectbox.entity

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.NoteOrigin
import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class NoteEntity(
  @Id var id: Long = 0,
  var title: String = "",
  var bodyMarkdown: String = "",
  /** [NoteOrigin] name; ObjectBox 5.4.2 does not persist enums directly. */
  var origin: String = NoteOrigin.USER.name,
  var createdAt: Long = 0,
  @Index var updatedAt: Long = 0,
  @Index var deletedAt: Long? = null,
  /** [IndexState] name; ObjectBox 5.4.2 does not persist enums directly. */
  var indexState: String = IndexState.NOT_INDEXED.name,
  var aiResultId: Long? = null,
)
