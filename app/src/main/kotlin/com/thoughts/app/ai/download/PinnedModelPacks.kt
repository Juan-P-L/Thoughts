package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.PinnedModelPack

/**
 * The single production model-pack manifest.
 *
 * The LLM entry pins the verified immutable official Gemma4 E2B artifact. The historical release in
 * `Juan-P-L/Thoughts-model-packs` remains unchanged. The embedding entry is the official versioned MediaPipe task bundle; its
 * `sizeBytes` and SHA-256 pin the tokenizer and the unchanged EmbeddingGemma 300M
 * weights together. The pinned release assets are immutable; changing one is an explicit artifact action, not
 * a runtime update. Any change must use an explicit versioned source and re-verify the exact size and
 * SHA-256 of the new bytes before the pin is updated here.
 *
 * Validation stays fail-closed: a partial, non-HTTPS, non-lowercase-digest, non-positive-size, or
 * unsafe-name entry is rejected before any request. Blank/partial entries exist only as synthetic
 * test shapes. See `docs/specs/model-pack-download.md` and `model-packs/NOTICE.txt`.
 */
object PinnedModelPacks {
  val PRODUCTION: List<PinnedModelPack> = listOf(
    PinnedModelPack(
      role = ModelPackRole.LLM,
      runtime = ModelPackRuntime.LITERT_LM,
      format = ModelPackFormat.LITERTLM,
      version = "gemma-4-e2b-it",
      fileName = "gemma-4-E2B-it.litertlm",
      sizeBytes = 2_588_147_712L,
      sha256 = "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c",
      sourceUrl = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/2e12bfd869b2962984f97a1f2a26807316d534cc/gemma-4-E2B-it.litertlm",
      license = "Apache License 2.0",
    ),
    PinnedModelPack(
      role = ModelPackRole.EMBEDDING,
      runtime = ModelPackRuntime.MEDIAPIPE_TEXT,
      format = ModelPackFormat.TASK,
      version = "embeddinggemma-300m-task-v1",
      fileName = "embedding_gemma.task",
      sizeBytes = 183_816_181L,
      sha256 = "913b7a1edc7c7c3d1da3979ec1d0648ed9e0a370f181bb59ab177ca4b97707ad",
      sourceUrl = "https://storage.googleapis.com/mediapipe-models/text_embedder/embedding_gemma/int4int8/1/embedding_gemma.task",
      license = "Gemma Terms of Use",
    ),
  )
}
