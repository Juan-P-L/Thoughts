package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class NoteTagEntity(
  @Id var id: Long = 0,
  @Index var noteId: Long = 0,
  @Index var tagId: Long = 0,
  var createdAt: Long = 0,
)
