package com.thoughts.app.feature.ai

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.AiReadinessSnapshot
import com.thoughts.app.domain.setup.EngineWarmupPhase
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import com.thoughts.app.domain.setup.ModelSetup
import com.thoughts.app.domain.setup.deriveAiReadiness
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Combines the readiness inputs into one immutable UI state and owns the setup commands.
 *
 * Readiness is derived only from the observed pack rows and the index manifest. The ViewModel never
 * imports the download engine: it talks to the `domain/setup` ports, so the `feature` layer stays
 * independent of `ai` and `data`. License acceptance is enforced here as well as in the button state:
 * [downloadAll] returns without effect unless acceptance is already recorded or the checkbox was
 * explicitly ticked; ticking the checkbox alone persists nothing.
 */
class AiSetupViewModel(
  private val modelPackRepository: ModelPackRepository,
  private val indexManifestRepository: IndexManifestRepository,
  private val licenseStore: LicenseAcceptanceStore,
  private val modelSetup: ModelSetup,
  private val warmup: AiEngineWarmup,
  private val pinnedPacks: List<PinnedModelPack>,
  private val clock: () -> Long = { System.currentTimeMillis() },
) : ViewModel() {

  private val licenseChecked = MutableStateFlow(false)

  private val _uiState = MutableStateFlow(initialState())
  val uiState: StateFlow<AiSetupUiState> = _uiState.asStateFlow()

  init {
    viewModelScope.launch {
      combine(
        combine(modelPackRepository.observeAll(), indexManifestRepository.observe()) { packs, manifest ->
          packs to manifest
        },
        combine(licenseStore.isAccepted, licenseChecked) { accepted, checked -> accepted to checked },
        combine(modelSetup.status, modelSetup.sessionActive) { status, active -> status to active },
        combine(warmup.observe(AiCapability.TRANSFORM), warmup.observe(AiCapability.ASK)) { transform, ask ->
          transform to ask
        },
      ) { (packs, manifest), (accepted, checked), (status, active), (transformWarmup, askWarmup) ->
        buildState(
          snapshot = deriveAiReadiness(packs, manifest, pinnedPacks),
          licenseAccepted = accepted,
          licenseChecked = checked,
          status = status,
          sessionActive = active,
          transformWarmup = transformWarmup,
          askWarmup = askWarmup,
        )
      }
        .distinctUntilChanged()
        .collect { state -> _uiState.value = state }
    }
  }

  /** Local checkbox state only; acceptance is persisted by [downloadAll] or [acceptLicense]. */
  fun setLicenseChecked(checked: Boolean) {
    licenseChecked.value = checked
  }

  /** Persists the Gemma Terms acceptance. Idempotent: an existing record is not rewritten. */
  fun acceptLicense() {
    viewModelScope.launch { persistAcceptanceIfNeeded() }
  }

  /**
   * Starts the single coordinated download session. Does nothing while a session is active, and
   * does nothing before acceptance unless the user ticked the checkbox in this session.
   */
  fun downloadAll() {
    viewModelScope.launch {
      if (modelSetup.sessionActive.value) return@launch
      val accepted = licenseStore.isAccepted.first()
      if (!accepted) {
        if (!licenseChecked.value) return@launch
        licenseStore.accept(clock())
      }
      modelSetup.downloadAll()
    }
  }

  /** Retry after a failure resumes from the engine's partial file. */
  fun retryDownload() {
    downloadAll()
  }

  fun cancelDownload() {
    modelSetup.cancel()
  }

  /** Runs the engine handshake once the capability is ready; no-op otherwise. */
  fun prepare(capability: AiCapability) {
    val snapshot = _uiState.value.readiness
    val ready =
      when (capability) {
        AiCapability.TRANSFORM -> snapshot.transform.isReady
        AiCapability.ASK -> snapshot.ask.isReady
      }
    if (ready) warmup.prepare(capability)
  }

  private suspend fun persistAcceptanceIfNeeded() {
    if (!licenseStore.isAccepted.first()) {
      licenseStore.accept(clock())
    }
  }

  private fun initialState(): AiSetupUiState =
    buildState(
      snapshot = deriveAiReadiness(emptyList(), null),
      licenseAccepted = false,
      licenseChecked = false,
      status = ModelPackDownloadStatus.Idle,
      sessionActive = false,
      transformWarmup = EngineWarmupPhase.Cold,
      askWarmup = EngineWarmupPhase.Cold,
    )

  private fun buildState(
    snapshot: AiReadinessSnapshot,
    licenseAccepted: Boolean,
    licenseChecked: Boolean,
    status: ModelPackDownloadStatus,
    sessionActive: Boolean,
    transformWarmup: EngineWarmupPhase,
    askWarmup: EngineWarmupPhase,
  ): AiSetupUiState {
    val packs = buildModelPackRows(pinnedPacks, snapshot, status, sessionActive)
    return AiSetupUiState(
      readiness = snapshot,
      packs = packs,
      licenseAccepted = licenseAccepted,
      licenseChecked = licenseChecked,
      downloadStatus = status,
      sessionActive = sessionActive,
      transformWarmup = transformWarmup,
      askWarmup = askWarmup,
      error = aiSetupError(status, snapshot, packs),
    )
  }

  class Factory(
    private val modelPackRepository: ModelPackRepository,
    private val indexManifestRepository: IndexManifestRepository,
    private val licenseStore: LicenseAcceptanceStore,
    private val modelSetup: ModelSetup,
    private val warmup: AiEngineWarmup,
    private val pinnedPacks: List<PinnedModelPack>,
    private val clock: () -> Long = { System.currentTimeMillis() },
  ) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
      AiSetupViewModel(
        modelPackRepository = modelPackRepository,
        indexManifestRepository = indexManifestRepository,
        licenseStore = licenseStore,
        modelSetup = modelSetup,
        warmup = warmup,
        pinnedPacks = pinnedPacks,
        clock = clock,
      ) as T
  }
}
