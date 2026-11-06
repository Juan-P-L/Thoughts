package com.thoughts.app.data.objectbox.entity

import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Unique

@Entity
data class TagEntity(
  @Id var id: Long = 0,
  var name: String = "",
  /** Case-normalized name; the unique constraint enforces case-insensitive tag identity. */
  @Unique var normalizedName: String = "",
  var createdAt: Long = 0,
)
