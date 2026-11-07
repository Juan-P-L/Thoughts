package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.TagEntity
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.model.normalizeTagName

fun Tag.toEntity(): TagEntity = TagEntity(
  id = id,
  name = name.trim(),
  normalizedName = normalizeTagName(name),
  createdAt = createdAt,
)

fun TagEntity.toDomain(): Tag = Tag(
  id = id,
  name = name,
  createdAt = createdAt,
)
