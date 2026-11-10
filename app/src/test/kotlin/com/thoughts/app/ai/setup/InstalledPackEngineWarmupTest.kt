package com.thoughts.app.ai.setup

import com.thoughts.app.ai.download.FakeModelPackRepository
import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.EngineWarmupFailure
import com.thoughts.app.domain.setup.EngineWarmupPhase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class InstalledPackEngineWarmupTest {

  private val llmPin = pin(ModelPackRole.LLM, "gemma.litertlm")
  private val embeddingPin = pin(ModelPackRole.EMBEDDING, "embedding.tflite")
  private val pins = listOf(llmPin, embeddingPin)
  private val repository = FakeModelPackRepository()

  @Test
  fun startsColdBeforeAnyPrepare() = runTest {
    val warmup = warmup(this)

    assertEquals(EngineWarmupPhase.Cold, warmup.observe(AiCapability.TRANSFORM).value)
    assertEquals(EngineWarmupPhase.Cold, warmup.observe(AiCapability.ASK).value)
  }

  @Test
  fun transformWarmsWithOnlyTheLanguagePack() = runTest {
    repository.upsert(llmPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    val warmup = warmup(this)

    warmup.prepare(AiCapability.TRANSFORM)
    assertEquals(EngineWarmupPhase.Warming, warmup.observe(AiCapability.TRANSFORM).value)

    advanceUntilIdle()
    assertEquals(EngineWarmupPhase.Warm, warmup.observe(AiCapability.TRANSFORM).value)
  }

  @Test
  fun askWarmsOnlyWithBothPacksMatchingThePins() = runTest {
    repository.upsert(llmPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    repository.upsert(embeddingPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    val warmup = warmup(this)

    warmup.prepare(AiCapability.ASK)
    advanceUntilIdle()

    assertEquals(EngineWarmupPhase.Warm, warmup.observe(AiCapability.ASK).value)
  }

  @Test
  fun missingRowFailsAsNotInstalled() = runTest {
    val warmup = warmup(this)

    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()

    assertEquals(
      EngineWarmupPhase.Failed(EngineWarmupFailure.NOT_INSTALLED),
      warmup.observe(AiCapability.TRANSFORM).value,
    )
  }

  @Test
  fun nonInstalledRowFailsAsNotInstalled() = runTest {
    repository.upsert(llmPin.toModelPack(ModelPackState.CORRUPT))
    val warmup = warmup(this)

    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()

    assertEquals(
      EngineWarmupPhase.Failed(EngineWarmupFailure.NOT_INSTALLED),
      warmup.observe(AiCapability.TRANSFORM).value,
    )
  }

  @Test
  fun staleVersionFileNameSizeShaRuntimeOrFormatFailsAsStalePack() = runTest {
    val exact = llmPin.toModelPack(ModelPackState.INSTALLED, 1_000)
    val staleRows =
      listOf(
        exact.copy(version = "old"),
        exact.copy(fileName = "other.litertlm"),
        exact.copy(sizeBytes = exact.sizeBytes + 1),
        exact.copy(sha256 = "0".repeat(64)),
        exact.copy(runtime = ModelPackRuntime.MEDIAPIPE_TEXT),
        exact.copy(format = ModelPackFormat.TFLITE),
      )

    for (stale in staleRows) {
      val repository = FakeModelPackRepository()
      repository.upsert(stale)
      val warmup = warmup(this, repository)

      warmup.prepare(AiCapability.TRANSFORM)
      advanceUntilIdle()

      assertEquals(
        "Expected STALE_PACK for $stale",
        EngineWarmupPhase.Failed(EngineWarmupFailure.STALE_PACK),
        warmup.observe(AiCapability.TRANSFORM).value,
      )
    }
  }

  @Test
  fun askFailsWhenTheEmbeddingRowDoesNotMatch() = runTest {
    repository.upsert(llmPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    repository.upsert(
      embeddingPin.toModelPack(ModelPackState.INSTALLED, 1_000).copy(sha256 = "f".repeat(64)),
    )
    val warmup = warmup(this)

    warmup.prepare(AiCapability.ASK)
    advanceUntilIdle()

    assertEquals(
      EngineWarmupPhase.Failed(EngineWarmupFailure.STALE_PACK),
      warmup.observe(AiCapability.ASK).value,
    )
  }

  @Test
  fun aSecondPrepareWhileWarmOrWarmingDoesNoWork() = runTest {
    repository.upsert(llmPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    val warmup = warmup(this)

    warmup.prepare(AiCapability.TRANSFORM)
    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()

    assertEquals(1, repository.listAllCalls)
    assertEquals(EngineWarmupPhase.Warm, warmup.observe(AiCapability.TRANSFORM).value)

    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()
    assertEquals(1, repository.listAllCalls)
  }

  @Test
  fun aFailedHandshakeCanBeRetriedAfterThePackIsInstalled() = runTest {
    val warmup = warmup(this)

    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()
    assertEquals(
      EngineWarmupPhase.Failed(EngineWarmupFailure.NOT_INSTALLED),
      warmup.observe(AiCapability.TRANSFORM).value,
    )

    repository.upsert(llmPin.toModelPack(ModelPackState.INSTALLED, 1_000))
    warmup.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()

    assertEquals(EngineWarmupPhase.Warm, warmup.observe(AiCapability.TRANSFORM).value)
  }

  private fun warmup(
    scope: CoroutineScope,
    repository: FakeModelPackRepository = this.repository,
  ): InstalledPackEngineWarmup =
    InstalledPackEngineWarmup(manifest = pins, modelPacks = repository, scope = scope)

  private fun pin(role: ModelPackRole, fileName: String): PinnedModelPack =
    PinnedModelPack(
      role = role,
      runtime = if (role == ModelPackRole.LLM) ModelPackRuntime.LITERT_LM else ModelPackRuntime.MEDIAPIPE_TEXT,
      format = if (role == ModelPackRole.LLM) ModelPackFormat.LITERTLM else ModelPackFormat.TFLITE,
      version = "test-${role.name.lowercase()}",
      fileName = fileName,
      sizeBytes = 1_024,
      sha256 = "a".repeat(64),
      sourceUrl = "https://example.test/$fileName",
      license = "Gemma Terms of Use",
    )
}
