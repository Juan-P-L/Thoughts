package com.thoughts.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import com.thoughts.app.data.preferences.DataStoreAppLanguageStore
import com.thoughts.app.domain.settings.AppLanguage
import java.io.File
import java.nio.file.Files
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DataStoreAppLanguageStoreTest {

  private lateinit var directory: File
  private lateinit var scope: CoroutineScope
  private lateinit var store: DataStoreAppLanguageStore

  @Before
  fun setUp() {
    directory = Files.createTempDirectory("app-language-store").toFile()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    store = DataStoreAppLanguageStore(dataStore(scope))
  }

  @After
  fun tearDown() {
    scope.cancel()
    directory.deleteRecursively()
  }

  @Test
  fun languageDefaultsToEnglish() = runBlocking {
    assertEquals(AppLanguage.ENGLISH, store.language.first())
  }

  @Test
  fun spanishSurvivesReopeningThePreferencesFile() = runBlocking {
    store.set(AppLanguage.SPANISH)
    assertEquals(AppLanguage.SPANISH, store.language.first())
    assertTrue(File(directory, "app_language.preferences_pb").isFile)

    scope.cancel()
    scope.coroutineContext[Job]?.join()

    val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val reopened = DataStoreAppLanguageStore(dataStore(reopenedScope))
      assertEquals(AppLanguage.SPANISH, reopened.language.first())
    } finally {
      reopenedScope.cancel()
    }
  }

  /**
   * Uses an in-memory [DataStore] for the write-write sequence because the AndroidX file storage on
   * a Windows host JVM cannot rename over an existing preferences file, so a second real-file write
   * fails with an environment-only rename error. The file-backed tests above cover the real
   * preference file, including reopening it.
   */
  @Test
  fun switchingBackToEnglishPersistsTheChoice() = runBlocking {
    val store = DataStoreAppLanguageStore(InMemoryPreferencesDataStore())
    store.set(AppLanguage.SPANISH)
    assertEquals(AppLanguage.SPANISH, store.language.first())

    store.set(AppLanguage.ENGLISH)

    assertEquals(AppLanguage.ENGLISH, store.language.first())
  }

  @Test
  fun clearingReturnsToTheEnglishDefault() = runBlocking {
    val store = DataStoreAppLanguageStore(InMemoryPreferencesDataStore())
    store.set(AppLanguage.SPANISH)

    store.clear()

    assertEquals(AppLanguage.ENGLISH, store.language.first())
  }

  @Test
  fun unknownStoredCodeFallsBackToEnglish() = runBlocking {
    val dataStore = InMemoryPreferencesDataStore()
    dataStore.edit { preferences ->
      preferences[DataStoreAppLanguageStore.LANGUAGE_CODE_KEY] = "fr"
    }

    assertEquals(AppLanguage.ENGLISH, DataStoreAppLanguageStore(dataStore).language.first())
  }

  private fun dataStore(scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
      scope = scope,
      produceFile = { File(directory, "app_language.preferences_pb") },
    )

  private class InMemoryPreferencesDataStore : DataStore<Preferences> {
    private val state = MutableStateFlow<Preferences>(emptyPreferences())

    override val data: Flow<Preferences> = state

    override suspend fun updateData(
      transform: suspend (t: Preferences) -> Preferences,
    ): Preferences {
      val updated = transform(state.value)
      state.value = updated
      return updated
    }
  }
}
