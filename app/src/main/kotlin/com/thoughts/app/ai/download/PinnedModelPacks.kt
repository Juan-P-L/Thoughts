package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.PinnedModelPack

/**
 * The single production model-pack manifest.
 *
 * RELEASE BLOCKER: `sourceUrl`, `sha256`, and `sizeBytes` are intentionally blank/zero because the
 * project-controlled HTTPS host and the verified digests do not exist yet. Do not invent values and
 * do not commit an unverified URL. Until this constant is completed the download engine reports
 * `NotConfigured` and never opens a connection.
 *
 * Release checklist: fill each role with a verified project-controlled HTTPS URL, the lowercase
 * 64-hex SHA-256 of the exact hosted bytes, and the exact byte length; re-download once and re-hash
 * to confirm. See `docs/specs/model-pack-download.md` and `docs/risks-and-open-questions.md`.
 */
object PinnedModelPacks {
  val PRODUCTION: List<PinnedModelPack> = listOf(
    PinnedModelPack(
      role = ModelPackRole.LLM,
      runtime = ModelPackRuntime.LITERT_LM,
      format = ModelPackFormat.LITERTLM,
      version = "gemma-3-1b-it-int4-qat",
      fileName = "gemma3-1b-it-int4.litertlm",
      sizeBytes = 0,
      sha256 = "",
      sourceUrl = "",
      license = "Gemma Terms of Use",
    ),
    PinnedModelPack(
      role = ModelPackRole.EMBEDDING,
      runtime = ModelPackRuntime.MEDIAPIPE_TEXT,
      format = ModelPackFormat.TASK,
      version = "embeddinggemma-300m",
      fileName = "embeddinggemma-300m.task",
      sizeBytes = 0,
      sha256 = "",
      sourceUrl = "",
      license = "Gemma Terms of Use",
    ),
  )
}
