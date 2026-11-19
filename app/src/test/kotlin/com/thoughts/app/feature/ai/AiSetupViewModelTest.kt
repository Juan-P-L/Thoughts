package com.thoughts.app.feature.ai

import com.thoughts.app.ai.download.FakeModelPackRepository
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.ai.indexing.FakeIndexManifestRepository
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.ModelPack
import com.thoughts.app.domain.model.ModelPackDownloadFailure
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.toModelPack
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiReadiness
import com.thoughts.app.domain.setup.AiReadinessBlocker
import com.thoughts.app.domain.setup.EngineWarmupFailure
import com.thoughts.app.domain.setup.EngineWarmupPhase
import com.thoughts.app.feature.notes.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AiSetupViewModelTest {

  @get:Rule val mainDispatcherRule = MainDispatcherRule()

  private val repository = FakeModelPackRepository()
  private val indexRepository = FakeIndexManifestRepository()
  private val licenseStore = FakeLicenseAcceptanceStore()
  private val setup = FakeModelSetup()
  private val warmup = FakeAiEngineWarmup()

  private fun newViewModel() =
    AiSetupViewModel(
      modelPackRepository = repository,
      indexManifestRepository = indexRepository,
      licenseStore = licenseStore,
      modelSetup = setup,
      warmup = warmup,
      pinnedPacks = PinnedModelPacks.PRODUCTION,
      clock = { NOW },
    )

  @Test
  fun resolvesNotesOnlyDegradedAndReadyFromTheObservedInputs() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()

    assertEquals(AiReadiness.NOTES_ONLY, viewModel.uiState.value.readiness.readiness)
    assertEquals(2, viewModel.uiState.value.packs.size)
    assertTrue(viewModel.uiState.value.packs.all { it.status == ModelPackRowStatus.NOT_DOWNLOADED })

    repository.upsert(installed(ModelPackRole.LLM))
    advanceUntilIdle()
    assertEquals(AiReadiness.DEGRADED, viewModel.uiState.value.readiness.readiness)
    assertTrue(viewModel.uiState.value.readiness.transform.isReady)
    assertEquals(
      listOf(AiReadinessBlocker.EMBEDDING_PACK, AiReadinessBlocker.INDEX),
      viewModel.uiState.value.readiness.ask.blockers.toList(),
    )

    repository.upsert(installed(ModelPackRole.EMBEDDING))
    advanceUntilIdle()
    assertEquals(
      listOf(AiReadinessBlocker.INDEX),
      viewModel.uiState.value.readiness.ask.blockers.toList(),
    )

    indexRepository.upsert(usableManifest())
    advanceUntilIdle()
    assertEquals(AiReadiness.READY, viewModel.uiState.value.readiness.readiness)
    assertTrue(viewModel.uiState.value.readiness.ask.isReady)
  }

  @Test
  fun downloadDoesNothingBeforeAcceptanceAndStartsOnceAfterIt() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.downloadAll()
    advanceUntilIdle()
    assertEquals(0, setup.downloadAllCalls)
    assertTrue(licenseStore.acceptCalls.isEmpty())

    viewModel.setLicenseChecked(true)
    advanceUntilIdle()
    viewModel.downloadAll()
    advanceUntilIdle()

    assertEquals(1, setup.downloadAllCalls)
    assertEquals(listOf(NOW), licenseStore.acceptCalls)
  }

  @Test
  fun downloadAfterPersistedAcceptanceStartsWithoutRewritingAcceptance() = runTest {
    licenseStore.setAccepted(true)
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.downloadAll()
    advanceUntilIdle()

    assertEquals(1, setup.downloadAllCalls)
    assertTrue(licenseStore.acceptCalls.isEmpty())
  }

  @Test
  fun aSecondTapWhileTheSessionIsActiveIsIgnored() = runTest {
    licenseStore.setAccepted(true)
    val viewModel = newViewModel()
    advanceUntilIdle()

    setup.sessionActive.value = true
    advanceUntilIdle()
    viewModel.downloadAll()
    advanceUntilIdle()

    assertEquals(0, setup.downloadAllCalls)
  }

  @Test
  fun mapsDownloadVerifyingRetryingInstalledAndFailuresToTheRightRows() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()

    setup.sessionActive.value = true
    setup.status.value =
      ModelPackDownloadStatus.Downloading(
        role = ModelPackRole.LLM,
        bytesDownloaded = 50,
        totalBytes = 100,
        resumedFromBytes = 0,
        attempt = 1,
      )
    advanceUntilIdle()
    val downloading = viewModel.uiState.value.packs
    assertEquals(ModelPackRowStatus.DOWNLOADING, row(downloading, ModelPackRole.LLM).status)
    assertEquals(50, row(downloading, ModelPackRole.LLM).percent)
    assertEquals(50L, row(downloading, ModelPackRole.LLM).bytesDownloaded)
    assertEquals(ModelPackRowStatus.WAITING, row(downloading, ModelPackRole.EMBEDDING).status)

    setup.status.value = ModelPackDownloadStatus.Verifying(ModelPackRole.LLM, 100)
    advanceUntilIdle()
    assertEquals(
      ModelPackRowStatus.VERIFYING,
      row(viewModel.uiState.value.packs, ModelPackRole.LLM).status,
    )

    setup.status.value =
      ModelPackDownloadStatus.Retrying(
        role = ModelPackRole.LLM,
        attempt = 2,
        maxAttempts = 3,
        reason = ModelPackDownloadFailure.Network,
      )
    advanceUntilIdle()
    assertEquals(
      ModelPackRowStatus.RETRYING,
      row(viewModel.uiState.value.packs, ModelPackRole.LLM).status,
    )

    setup.status.value = ModelPackDownloadStatus.Installed(ModelPackRole.LLM, installed(ModelPackRole.LLM))
    advanceUntilIdle()
    assertEquals(
      ModelPackRowStatus.INSTALLED,
      row(viewModel.uiState.value.packs, ModelPackRole.LLM).status,
    )
    assertEquals(
      ModelPackRowStatus.WAITING,
      row(viewModel.uiState.value.packs, ModelPackRole.EMBEDDING).status,
    )

    setup.sessionActive.value = false
    setup.status.value =
      ModelPackDownloadStatus.BlockedInsufficientStorage(
        role = ModelPackRole.LLM,
        requiredBytes = 1_000,
        availableBytes = 100,
      )
    advanceUntilIdle()
    assertEquals(AiSetupError.Storage(1_000, 100), viewModel.uiState.value.error)

    setup.status.value =
      ModelPackDownloadStatus.Failed(
        role = ModelPackRole.LLM,
        reason = ModelPackDownloadFailure.Network,
        partialBytes = 10,
      )
    advanceUntilIdle()
    assertEquals(AiSetupError.DownloadFailed, viewModel.uiState.value.error)

    setup.status.value =
      ModelPackDownloadStatus.Corrupt(
        role = ModelPackRole.LLM,
        reason = ModelPackDownloadFailure.ChecksumMismatch,
      )
    advanceUntilIdle()
    assertEquals(
      ModelPackRowStatus.NEEDS_REDOWNLOAD,
      row(viewModel.uiState.value.packs, ModelPackRole.LLM).status,
    )
    assertEquals(AiSetupError.DownloadFailed, viewModel.uiState.value.error)
  }

  @Test
  fun cancelForwardsToTheSetupSession() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.cancelDownload()

    assertEquals(1, setup.cancelCalls)
  }

  @Test
  fun prepareRunsOnlyWhenTheCapabilityIsReadyAndFailedPhaseStaysVisible() = runTest {
    val viewModel = newViewModel()
    advanceUntilIdle()

    viewModel.prepare(AiCapability.TRANSFORM)
    viewModel.prepare(AiCapability.ASK)
    advanceUntilIdle()
    assertTrue(warmup.prepareCalls.isEmpty())

    repository.upsert(installed(ModelPackRole.LLM))
    advanceUntilIdle()
    viewModel.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()
    assertEquals(listOf(AiCapability.TRANSFORM), warmup.prepareCalls)

    val warming = viewModel.uiState.value.transformGate
    assertTrue(warming.isVisible)
    assertFalse(warming.actionEnabled)
    assertTrue(warming.isWarming)

    viewModel.prepare(AiCapability.TRANSFORM)
    advanceUntilIdle()
    assertEquals(listOf(AiCapability.TRANSFORM), warmup.prepareCalls)

    warmup.setPhase(AiCapability.TRANSFORM, EngineWarmupPhase.Warm)
    advanceUntilIdle()
    assertFalse(viewModel.uiState.value.transformGate.isVisible)
    assertTrue(viewModel.uiState.value.transformGate.actionEnabled)
    assertNull(viewModel.uiState.value.transformGate.failure)

    warmup.setPhase(
      AiCapability.TRANSFORM,
      EngineWarmupPhase.Failed(EngineWarmupFailure.STALE_PACK),
    )
    advanceUntilIdle()
    val failed = viewModel.uiState.value.transformGate
    assertTrue(failed.isVisible)
    assertFalse(failed.actionEnabled)
    assertEquals(EngineWarmupFailure.STALE_PACK, failed.failure)
    assertTrue(viewModel.uiState.value.engineFailed)
  }

  private fun row(
    rows: List<ModelPackRowUiState>,
    role: ModelPackRole,
  ): ModelPackRowUiState = rows.first { it.role == role }

  private fun installed(role: ModelPackRole): ModelPack {
    val pinned = PinnedModelPacks.PRODUCTION.first { it.role == role }
    return pinned.toModelPack(state = ModelPackState.INSTALLED, installedAt = NOW)
  }

  private fun usableManifest(): IndexManifest =
    IndexManifest(
      embeddingModelId = "embeddinggemma-300m-task-v1",
      chunkingVersion = 1,
      lexicalScorerVersion = 1,
      hnswIndexVersion = 1,
    )

  private companion object {
    const val NOW = 42L
  }
}
