package com.thoughts.app.domain.model

enum class ModelPackRole {
  LLM,
  EMBEDDING,
}

enum class ModelPackRuntime {
  LITERT_LM,
  MEDIAPIPE_TEXT,
}

enum class ModelPackFormat {
  LITERTLM,
  TFLITE,
  TASK,
}

enum class ModelPackState {
  ABSENT,
  DOWNLOADING,
  VERIFYING,
  INSTALLED,
  CORRUPT,
  FAILED,
}

/**
 * A versioned bundle for one model role. Model packs are independent of notes; AI Readiness and AI
 * Jobs reference them.
 */
data class ModelPack(
  val id: Long = 0,
  val role: ModelPackRole,
  val runtime: ModelPackRuntime,
  val format: ModelPackFormat,
  val version: String,
  val fileName: String,
  val sizeBytes: Long,
  val sha256: String,
  val sourceUrl: String,
  val license: String,
  val installedAt: Long? = null,
  val state: ModelPackState,
)
