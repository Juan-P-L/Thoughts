package com.thoughts.app.feature.settings

import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.settings.AppLanguageStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AppLanguageSelectionTest {
  @Test fun failedWriteKeepsPersistedLanguageAndRetryCanApplyTheChoice() = runTest {
    val store = FaultStore()
    val selection = AppLanguageSelection(store)
    selection.select(AppLanguage.SPANISH)
    assertEquals(AppLanguage.ENGLISH, store.language.value)
    assertEquals(AppLanguage.SPANISH, selection.failedLanguage.value)
    store.error = null
    selection.select(requireNotNull(selection.failedLanguage.value))
    assertEquals(AppLanguage.SPANISH, store.language.value)
    assertNull(selection.failedLanguage.value)
  }

  @Test fun cancellationPropagatesWithoutPretendingThereWasAWriteFailure() = runTest {
    val store = FaultStore().apply { error = CancellationException("cancelled") }
    val selection = AppLanguageSelection(store)
    try {
      selection.select(AppLanguage.SPANISH)
      fail("Cancellation must propagate")
    } catch (_: CancellationException) {
      assertEquals(AppLanguage.ENGLISH, store.language.value)
      assertNull(selection.failedLanguage.value)
    }
  }

  @Test fun laterExplicitChoiceReplacesFailedTarget() = runTest {
    val store = FaultStore()
    val selection = AppLanguageSelection(store)
    selection.select(AppLanguage.SPANISH)
    store.error = null
    selection.select(AppLanguage.ENGLISH)
    assertEquals(AppLanguage.ENGLISH, store.language.value)
    assertNull(selection.failedLanguage.value)
  }

  private class FaultStore : AppLanguageStore {
    override val language = MutableStateFlow(AppLanguage.ENGLISH)
    var error: Exception? = IOException("disk full")
    override suspend fun set(language: AppLanguage) {
      error?.let { throw it }
      this.language.value = language
    }
    override suspend fun clear() { language.value = AppLanguage.ENGLISH }
  }
}
