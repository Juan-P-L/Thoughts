package com.thoughts.app.feature.ai

import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory acceptance record that counts persisted writes. */
class FakeLicenseAcceptanceStore : LicenseAcceptanceStore {
  private val accepted = MutableStateFlow(false)

  val acceptCalls = mutableListOf<Long>()
  var clearCalls: Int = 0
    private set

  override val isAccepted: Flow<Boolean> = accepted

  override suspend fun accept(acceptedAtMillis: Long) {
    acceptCalls += acceptedAtMillis
    accepted.value = true
  }

  override suspend fun clear() {
    clearCalls += 1
    accepted.value = false
  }

  fun setAccepted(value: Boolean) {
    accepted.value = value
  }
}
