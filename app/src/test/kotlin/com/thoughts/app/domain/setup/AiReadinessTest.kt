package com.thoughts.app.domain.setup

import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.model.toModelPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiReadinessTest {

  private val llmInstalled = pack(ModelPackRole.LLM, ModelPackState.INSTALLED)
  private val embeddingInstalled = pack(ModelPackRole.EMBEDDING, ModelPackState.INSTALLED)
  private val usableManifest =
    IndexManifest(
      embeddingModelId = "embeddinggemma-300m",
      chunkingVersion = 1,
      lexicalScorerVersion = 1,
      hnswIndexVersion = 1,
    )

  @Test
  fun noRowsIsNotesOnlyWithEveryBlockerInDisplayOrder() {
    val snapshot = deriveAiReadiness(emptyList(), null)

    assertEquals(AiReadiness.NOTES_ONLY, snapshot.readiness)
    assertFalse(snapshot.transform.isReady)
    assertEquals(
      listOf(AiReadinessBlocker.LANGUAGE_PACK),
      snapshot.transform.blockers.toList(),
    )
    assertFalse(snapshot.ask.isReady)
    assertEquals(
      listOf(
        AiReadinessBlocker.LANGUAGE_PACK,
        AiReadinessBlocker.EMBEDDING_PACK,
        AiReadinessBlocker.INDEX,
      ),
      snapshot.ask.blockers.toList(),
    )
    assertFalse(snapshot.indexUsable)
  }

  @Test
  fun llmOnlyIsDegradedAndTransformIsReady() {
    val snapshot = deriveAiReadiness(listOf(llmInstalled), null)

    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
    assertTrue(snapshot.transform.isReady)
    assertEquals(emptySet<AiReadinessBlocker>(), snapshot.transform.blockers)
    assertEquals(
      listOf(AiReadinessBlocker.EMBEDDING_PACK, AiReadinessBlocker.INDEX),
      snapshot.ask.blockers.toList(),
    )
  }

  @Test
  fun bothPacksWithoutIndexIsDegraded() {
    val snapshot = deriveAiReadiness(listOf(llmInstalled, embeddingInstalled), null)

    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
    assertTrue(snapshot.transform.isReady)
    assertEquals(listOf(AiReadinessBlocker.INDEX), snapshot.ask.blockers.toList())
  }

  @Test
  fun bothPacksWithUsableIndexIsReady() {
    val snapshot = deriveAiReadiness(listOf(llmInstalled, embeddingInstalled), usableManifest)

    assertEquals(AiReadiness.READY, snapshot.readiness)
    assertTrue(snapshot.transform.isReady)
    assertTrue(snapshot.ask.isReady)
    assertTrue(snapshot.indexUsable)
  }

  @Test
  fun corruptLlmLeavesTransformBlockedAndAskWaitingForTheLanguagePackAndIndex() {
    val snapshot =
      deriveAiReadiness(
        listOf(
          pack(ModelPackRole.LLM, ModelPackState.CORRUPT),
          embeddingInstalled,
        ),
        null,
      )

    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
    assertEquals(listOf(AiReadinessBlocker.LANGUAGE_PACK), snapshot.transform.blockers.toList())
    assertEquals(
      listOf(AiReadinessBlocker.LANGUAGE_PACK, AiReadinessBlocker.INDEX),
      snapshot.ask.blockers.toList(),
    )
  }

  @Test
  fun failedPacksAreNotUsable() {
    val snapshot =
      deriveAiReadiness(
        listOf(
          pack(ModelPackRole.LLM, ModelPackState.FAILED),
          pack(ModelPackRole.EMBEDDING, ModelPackState.FAILED),
        ),
        usableManifest,
      )

    assertEquals(AiReadiness.NOTES_ONLY, snapshot.readiness)
    assertFalse(snapshot.transform.isReady)
    assertFalse(snapshot.ask.isReady)
  }

  @Test
  fun embeddingOnlyIsDegradedWithoutMakingTransformReady() {
    val snapshot = deriveAiReadiness(listOf(embeddingInstalled), usableManifest)

    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
    assertFalse(snapshot.transform.isReady)
    // The embedding pack and index are usable; only the language pack blocks Ask.
    assertEquals(listOf(AiReadinessBlocker.LANGUAGE_PACK), snapshot.ask.blockers.toList())
  }

  @Test
  fun transformNeverDependsOnTheEmbeddingPackOrIndex() {
    val snapshot = deriveAiReadiness(listOf(llmInstalled), usableManifest)

    assertTrue(snapshot.transform.isReady)
    assertTrue(snapshot.transform.blockers.isEmpty())
    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
  }

  @Test
  fun duplicateRolesKeepTheFirstRow() {
    val snapshot =
      deriveAiReadiness(
        listOf(
          llmInstalled,
          pack(ModelPackRole.LLM, ModelPackState.CORRUPT),
          embeddingInstalled,
        ),
        usableManifest,
      )

    assertEquals(ModelPackState.INSTALLED, snapshot.llmPack?.state)
    assertEquals(AiReadiness.READY, snapshot.readiness)
  }

  @Test
  fun unknownRolesAndAbsentRowsAreTolerated() {
    val snapshot =
      deriveAiReadiness(
        listOf(embeddingInstalled.copy(role = ModelPackRole.LLM)),
        usableManifest,
      )

    // The copy is an LLM row, so it makes Transform ready but not Ask (no embedding row).
    assertTrue(snapshot.transform.isReady)
    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
  }

  @Test
  fun blankEmbeddingModelIdMakesTheIndexUnusable() {
    val blankId = usableManifest.copy(embeddingModelId = " ")
    val snapshot = deriveAiReadiness(listOf(llmInstalled, embeddingInstalled), blankId)

    assertFalse(snapshot.indexUsable)
    assertEquals(listOf(AiReadinessBlocker.INDEX), snapshot.ask.blockers.toList())
    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
  }

  @Test
  fun zeroHnswVersionMakesTheIndexUnusable() {
    val zeroVersion = usableManifest.copy(hnswIndexVersion = 0)
    val snapshot = deriveAiReadiness(listOf(llmInstalled, embeddingInstalled), zeroVersion)

    assertFalse(snapshot.indexUsable)
    assertEquals(AiReadiness.DEGRADED, snapshot.readiness)
  }

  @Test
  fun pinnedPackMatchesAnExactInstalledRow() {
    val pinned = pinned()
    val row = pinned.toModelPack(ModelPackState.INSTALLED, installedAt = 1_000)

    assertTrue(pinned.matchesInstalled(row))
  }

  @Test
  fun pinnedPackRejectsEveryMismatchedField() {
    val pinned = pinned()
    val row = pinned.toModelPack(ModelPackState.INSTALLED, installedAt = 1_000)

    assertFalse(pinned.matchesInstalled(row.copy(role = ModelPackRole.EMBEDDING)))
    assertFalse(pinned.matchesInstalled(row.copy(runtime = ModelPackRuntime.MEDIAPIPE_TEXT)))
    assertFalse(pinned.matchesInstalled(row.copy(format = ModelPackFormat.TFLITE)))
    assertFalse(pinned.matchesInstalled(row.copy(version = "other")))
    assertFalse(pinned.matchesInstalled(row.copy(fileName = "other.litertlm")))
    assertFalse(pinned.matchesInstalled(row.copy(sizeBytes = row.sizeBytes + 1)))
    assertFalse(pinned.matchesInstalled(row.copy(sha256 = "0".repeat(64))))
    assertFalse(pinned.matchesInstalled(row.copy(sourceUrl = "https://example.test/model")))
    assertFalse(pinned.matchesInstalled(row.copy(license = "Other")))
  }

  private fun pinned(): PinnedModelPack =
    PinnedModelPack(
      role = ModelPackRole.LLM,
      runtime = ModelPackRuntime.LITERT_LM,
      format = ModelPackFormat.LITERTLM,
      version = "gemma-3-1b-it-int4-qat",
      fileName = "gemma3-1b-it-int4.litertlm",
      sizeBytes = 584_417_280L,
      sha256 = "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be",
      sourceUrl = "https://example.test/gemma3-1b-it-int4.litertlm",
      license = "Gemma Terms of Use",
    )

  private fun pack(role: ModelPackRole, state: ModelPackState): ModelPack =
    ModelPack(
      role = role,
      runtime = if (role == ModelPackRole.LLM) ModelPackRuntime.LITERT_LM else ModelPackRuntime.MEDIAPIPE_TEXT,
      format = if (role == ModelPackRole.LLM) ModelPackFormat.LITERTLM else ModelPackFormat.TFLITE,
      version = if (role == ModelPackRole.LLM) "gemma-3-1b-it-int4-qat" else "embeddinggemma-300m",
      fileName = if (role == ModelPackRole.LLM) "gemma3-1b-it-int4.litertlm" else "embeddinggemma.tflite",
      sizeBytes = if (role == ModelPackRole.LLM) 584_417_280L else 179_132_472L,
      sha256 = "a".repeat(64),
      sourceUrl = "https://example.test/${role.name.lowercase()}",
      license = "Gemma Terms of Use",
      installedAt = if (state == ModelPackState.INSTALLED) 1_000 else null,
      state = state,
    )
}
