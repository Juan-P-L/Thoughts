package com.thoughts.app.domain.setup

import kotlinx.coroutines.flow.StateFlow

/** Transient, process-scoped state of the first model-engine handshake. Never persisted. */
sealed interface EngineWarmupPhase {
  data object Cold : EngineWarmupPhase

  data object Warming : EngineWarmupPhase

  data object Warm : EngineWarmupPhase

  data class Failed(val reason: EngineWarmupFailure) : EngineWarmupPhase
}

/** Why the handshake could not reach `Warm`. */
enum class EngineWarmupFailure {
  /** A required pack row is missing or not `INSTALLED`. */
  NOT_INSTALLED,

  /** The installed row does not match the compiled pin. */
  STALE_PACK,
}

/**
 * Process-wide engine warm-up port.
 *
 * `observe()` returns a stable flow per capability. `prepare()` is non-suspending, idempotent and
 * single-flight per capability, so it is safe to call from composition. This slice performs a
 * metadata handshake only: the future model loader replaces the production binding behind this port
 * and must keep the visible `Warming -> Warm | Failed` contract.
 */
interface AiEngineWarmup {
  fun observe(capability: AiCapability): StateFlow<EngineWarmupPhase>

  fun prepare(capability: AiCapability)
}
