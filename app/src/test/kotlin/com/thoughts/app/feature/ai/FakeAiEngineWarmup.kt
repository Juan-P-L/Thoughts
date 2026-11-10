package com.thoughts.app.feature.ai

import com.thoughts.app.domain.setup.AiCapability
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.EngineWarmupPhase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Mirrors the port's idempotent, single-flight contract without touching any model file. */
class FakeAiEngineWarmup : AiEngineWarmup {
  private val phases =
    AiCapability.entries.associateWith { MutableStateFlow<EngineWarmupPhase>(EngineWarmupPhase.Cold) }

  val prepareCalls = mutableListOf<AiCapability>()

  override fun observe(capability: AiCapability): StateFlow<EngineWarmupPhase> =
    phases.getValue(capability)

  override fun prepare(capability: AiCapability) {
    val phase = phases.getValue(capability)
    when (phase.value) {
      EngineWarmupPhase.Warming, EngineWarmupPhase.Warm -> return
      is EngineWarmupPhase.Failed, EngineWarmupPhase.Cold -> {
        prepareCalls += capability
        phase.value = EngineWarmupPhase.Warming
      }
    }
  }

  fun setPhase(capability: AiCapability, phase: EngineWarmupPhase) {
    phases.getValue(capability).value = phase
  }
}
