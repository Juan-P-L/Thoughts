package com.thoughts.app.ai.setup

import com.thoughts.app.ai.di.ApplicationScope
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.matchesInstalled
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.EngineWarmupFailure
import com.thoughts.app.domain.setup.EngineWarmupPhase
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Production engine handshake.
 *
 * This slice deliberately reads no model bytes. The handshake validates that every pack required by
 * the capability is present, `INSTALLED`, and exactly matches the compiled pin; that is enough to
 * make a stale or mismatched row impossible to hand to a future loader. The later model-loader
 * feature replaces this binding behind [AiEngineWarmup] and keeps the visible
 * `Cold -> Warming -> Warm | Failed` contract, which is what makes a multi-second first load
 * observable before the first AI action.
 */
@Singleton
class InstalledPackEngineWarmup @Inject constructor(
  private val manifest: List<PinnedModelPack>,
  private val modelPacks: ModelPackRepository,
  @param:ApplicationScope private val scope: CoroutineScope,
) : AiEngineWarmup {

  private val phases: Map<AiCapability, MutableStateFlow<EngineWarmupPhase>> =
    AiCapability.entries.associateWith { MutableStateFlow<EngineWarmupPhase>(EngineWarmupPhase.Cold) }

  private val lock = Any()

  override fun observe(capability: AiCapability): StateFlow<EngineWarmupPhase> =
    phases.getValue(capability).asStateFlow()

  override fun prepare(capability: AiCapability) {
    val phase = phases.getValue(capability)
    synchronized(lock) {
      when (phase.value) {
        EngineWarmupPhase.Warming, EngineWarmupPhase.Warm -> return
        is EngineWarmupPhase.Failed, EngineWarmupPhase.Cold -> phase.value = EngineWarmupPhase.Warming
      }
    }
    scope.launch { handshake(capability, phase) }
  }

  private suspend fun handshake(
    capability: AiCapability,
    phase: MutableStateFlow<EngineWarmupPhase>,
  ) {
    try {
      val requiredRoles =
        when (capability) {
          AiCapability.TRANSFORM -> listOf(ModelPackRole.LLM)
          AiCapability.ASK -> listOf(ModelPackRole.LLM, ModelPackRole.EMBEDDING)
        }
      val packs = modelPacks.listAll()

      for (role in requiredRoles) {
        val row = packs.firstOrNull { it.role == role }
        if (row == null || row.state != ModelPackState.INSTALLED) {
          phase.value = EngineWarmupPhase.Failed(EngineWarmupFailure.NOT_INSTALLED)
          return
        }
        val pinned = manifest.firstOrNull { it.role == role }
        if (pinned == null || !pinned.matchesInstalled(row)) {
          phase.value = EngineWarmupPhase.Failed(EngineWarmupFailure.STALE_PACK)
          return
        }
      }
      phase.value = EngineWarmupPhase.Warm
    } catch (cancelled: CancellationException) {
      throw cancelled
    } catch (_: Exception) {
      phase.value = EngineWarmupPhase.Failed(EngineWarmupFailure.NOT_INSTALLED)
    }
  }
}
