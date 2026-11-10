package com.thoughts.app.domain.setup

import kotlinx.coroutines.flow.Flow

/**
 * Local acknowledgement of the Gemma Terms of Use. Acceptance is required before the first model
 * download and is cleared only by uninstall or "clear data".
 */
interface LicenseAcceptanceStore {
  val isAccepted: Flow<Boolean>

  suspend fun accept(acceptedAtMillis: Long)

  /** Test/QA support: clears the local acceptance record. */
  suspend fun clear()
}
