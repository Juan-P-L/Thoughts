package com.thoughts.app.domain.setup

import com.thoughts.app.domain.model.ModelPackDownloadStatus
import kotlinx.coroutines.flow.StateFlow

/**
 * Application-scoped download session owner.
 *
 * The session downloads the language pack first and the embedding pack only after the language pack
 * reaches `Installed`/`AlreadyInstalled`. It survives leaving the setup screen but not process death.
 */
interface ModelSetup {
  /** Latest engine status; `Idle` before any session and after a process restart. */
  val status: StateFlow<ModelPackDownloadStatus>

  val sessionActive: StateFlow<Boolean>

  /** Starts the missing-pack session. No-op while a session is active. */
  fun downloadAll()

  fun cancel()
}
