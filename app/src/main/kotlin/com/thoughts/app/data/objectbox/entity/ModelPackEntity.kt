package com.thoughts.app.data.objectbox.entity

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import io.objectbox.annotation.Entity
import io.objectbox.annotation.Id
import io.objectbox.annotation.Index

@Entity
data class ModelPackEntity(
  @Id var id: Long = 0,
  /** [ModelPackRole] name; ObjectBox 5.4.2 does not persist enums directly. */
  @Index var role: String = ModelPackRole.LLM.name,
  /** [ModelPackRuntime] name. */
  var runtime: String = ModelPackRuntime.LITERT_LM.name,
  /** [ModelPackFormat] name. */
  var format: String = ModelPackFormat.LITERTLM.name,
  var version: String = "",
  var fileName: String = "",
  var sizeBytes: Long = 0,
  var sha256: String = "",
  var sourceUrl: String = "",
  var license: String = "",
  var installedAt: Long? = null,
  /** [ModelPackState] name. */
  var state: String = ModelPackState.ABSENT.name,
)
