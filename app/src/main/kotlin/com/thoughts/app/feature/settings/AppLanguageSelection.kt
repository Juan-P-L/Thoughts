package com.thoughts.app.feature.settings

import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.settings.AppLanguageStore
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Owns write feedback; the persisted store remains the sole source of visible language. */
class AppLanguageSelection(private val store: AppLanguageStore) {
  private val writes = Mutex()
  private val failure = MutableStateFlow<AppLanguage?>(null)
  val failedLanguage = failure.asStateFlow()

  suspend fun select(language: AppLanguage) = writes.withLock {
    try {
      store.set(language)
      failure.value = null
    } catch (_: IOException) {
      // Do not change the selected language on a failed write; cancellation still propagates.
      failure.value = language
    }
  }
}
