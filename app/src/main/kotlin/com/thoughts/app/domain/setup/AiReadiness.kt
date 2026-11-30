package com.thoughts.app.domain.setup

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION

/** Product-level AI readiness. `READY` requires every capability to be ready. */
enum class AiReadiness {
  NOTES_ONLY,
  DEGRADED,
  READY,
}

/** A product capability that needs a different subset of the local AI stack. */
enum class AiCapability {
  TRANSFORM,
  ASK,
}

/** What prevents one capability from running. */
enum class AiReadinessBlocker {
  LANGUAGE_PACK,
  EMBEDDING_PACK,
  INDEX,
}

/**
 * Readiness for one capability. [blockers] is a linked set, so its iteration order is the display
 * order: language pack, embedding pack, index.
 */
data class CapabilityReadiness(
  val capability: AiCapability,
  val isReady: Boolean,
  val blockers: Set<AiReadinessBlocker>,
)

/** Immutable readiness snapshot rendered by setup, Settings and the AI gates. */
data class AiReadinessSnapshot(
  val readiness: AiReadiness,
  val transform: CapabilityReadiness,
  val ask: CapabilityReadiness,
  val llmPack: ModelPack?,
  val embeddingPack: ModelPack?,
  val indexUsable: Boolean,
) {
  /** True when every model pack is installed, regardless of the index. */
  val packsInstalled: Boolean
    get() =
      llmPack?.state == ModelPackState.INSTALLED &&
        embeddingPack?.state == ModelPackState.INSTALLED
}

/**
 * Pure, total readiness derivation from the model-pack rows and the single index manifest.
 *
 * Only an `INSTALLED` row is usable; absent, `CORRUPT` and `FAILED` rows are not. The first row per
 * role wins, matching the one-row-per-role repository. Transform never depends on the embedding pack
 * or the index; Ask requires both packs and a usable index marker (`embeddingModelId` non-blank and
 * `hnswIndexVersion > 0`). `READY` is reachable only when both capabilities are ready.
 */
fun deriveAiReadiness(
  packs: List<ModelPack>,
  indexManifest: IndexManifest?,
  pins: List<PinnedModelPack> = emptyList(),
): AiReadinessSnapshot {
  val llmPack = packs.firstOrNull { it.role == ModelPackRole.LLM }
  val embeddingPack = packs.firstOrNull { it.role == ModelPackRole.EMBEDDING }
  val llmUsable = llmPack?.state == ModelPackState.INSTALLED &&
    (pins.isEmpty() || pins.any { it.role == ModelPackRole.LLM && it.matchesInstalled(llmPack) })
  val embeddingUsable = embeddingPack?.state == ModelPackState.INSTALLED &&
    (pins.isEmpty() || pins.any { it.role == ModelPackRole.EMBEDDING && it.matchesInstalled(embeddingPack) })
  val indexUsable =
    indexManifest != null &&
      indexManifest.embeddingModelId.isNotBlank() &&
      indexManifest.hnswIndexVersion > 0 &&
      (pins.isEmpty() || (indexManifest.embeddingModelId == pins.firstOrNull { it.role == ModelPackRole.EMBEDDING }?.version &&
        indexManifest.chunkingVersion == CURRENT_CHUNK_VERSION && indexManifest.hnswIndexVersion == 1))

  val transform =
    CapabilityReadiness(
      capability = AiCapability.TRANSFORM,
      isReady = llmUsable,
      blockers = blockers(llmUsable = llmUsable, embeddingUsable = true, indexUsable = true, includeAsk = false),
    )
  val ask =
    CapabilityReadiness(
      capability = AiCapability.ASK,
      isReady = llmUsable && embeddingUsable && indexUsable,
      blockers = blockers(llmUsable, embeddingUsable, indexUsable, includeAsk = true),
    )

  val readiness =
    when {
      !llmUsable && !embeddingUsable -> AiReadiness.NOTES_ONLY
      transform.isReady && ask.isReady -> AiReadiness.READY
      else -> AiReadiness.DEGRADED
    }

  return AiReadinessSnapshot(
    readiness = readiness,
    transform = transform,
    ask = ask,
    llmPack = llmPack,
    embeddingPack = embeddingPack,
    indexUsable = indexUsable,
  )
}

private fun blockers(
  llmUsable: Boolean,
  embeddingUsable: Boolean,
  indexUsable: Boolean,
  includeAsk: Boolean,
): Set<AiReadinessBlocker> {
  val result = linkedSetOf<AiReadinessBlocker>()
  if (!llmUsable) result += AiReadinessBlocker.LANGUAGE_PACK
  if (includeAsk) {
    if (!embeddingUsable) result += AiReadinessBlocker.EMBEDDING_PACK
    if (!indexUsable) result += AiReadinessBlocker.INDEX
  }
  return result
}
