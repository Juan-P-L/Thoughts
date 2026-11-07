package com.thoughts.app.data.objectbox.mapper

import com.thoughts.app.data.objectbox.entity.ModelPackEntity
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState

fun ModelPack.toEntity(): ModelPackEntity = ModelPackEntity(
  id = id,
  role = role.name,
  runtime = runtime.name,
  format = format.name,
  version = version,
  fileName = fileName,
  sizeBytes = sizeBytes,
  sha256 = sha256,
  sourceUrl = sourceUrl,
  license = license,
  installedAt = installedAt,
  state = state.name,
)

fun ModelPackEntity.toDomain(): ModelPack = ModelPack(
  id = id,
  role = ModelPackRole.valueOf(role),
  runtime = ModelPackRuntime.valueOf(runtime),
  format = ModelPackFormat.valueOf(format),
  version = version,
  fileName = fileName,
  sizeBytes = sizeBytes,
  sha256 = sha256,
  sourceUrl = sourceUrl,
  license = license,
  installedAt = installedAt,
  state = ModelPackState.valueOf(state),
)
