package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.PinnedModelPack

/**
 * The single production model-pack manifest.
 *
 * Both entries are verified against the public GitHub Release `model-packs-v1` in
 * `Juan-P-L/Thoughts-model-packs`: each `sourceUrl`, lowercase 64-hex `sha256`, and exact
 * `sizeBytes` matches the hosted, unmodified Gemma 3 1B IT INT4 QAT and EmbeddingGemma 300M
 * artifacts. The release assets are immutable for these pins; changing one is a release action, not
 * a runtime update. Any change must publish a new release tag and re-verify the exact size and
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
      version = "gemma-3-1b-it-int4-qat",
      fileName = "gemma3-1b-it-int4.litertlm",
      sizeBytes = 584_417_280L,
      sha256 = "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be",
      sourceUrl = "https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/gemma3-1b-it-int4.litertlm",
      license = "Gemma Terms of Use",
    ),
    PinnedModelPack(
      role = ModelPackRole.EMBEDDING,
      runtime = ModelPackRuntime.MEDIAPIPE_TEXT,
      format = ModelPackFormat.TFLITE,
      version = "embeddinggemma-300m",
      fileName = "embeddinggemma-300M_seq512_mixed-precision.tflite",
      sizeBytes = 179_132_472L,
      sha256 = "ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a",
      sourceUrl = "https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/embeddinggemma-300M_seq512_mixed-precision.tflite",
      license = "Gemma Terms of Use",
    ),
  )
}
