package com.thoughts.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.thoughts.app.data.preferences.DataStoreLicenseAcceptanceStore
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DataStoreLicenseAcceptanceStoreTest {

  private lateinit var directory: File
  private lateinit var scope: CoroutineScope
  private lateinit var store: DataStoreLicenseAcceptanceStore

  @Before
  fun setUp() {
    directory = Files.createTempDirectory("license-store").toFile()
    scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    store = DataStoreLicenseAcceptanceStore(dataStore(scope))
  }

  @After
  fun tearDown() {
    scope.cancel()
    directory.deleteRecursively()
  }

  @Test
  fun acceptanceDefaultsToFalse() = runBlocking {
    assertFalse(store.isAccepted.first())
  }

  @Test
  fun acceptEmitsTrue() = runBlocking {
    store.accept(1_234L)

    assertTrue(store.isAccepted.first())
    assertTrue(File(directory, "ai_setup.preferences_pb").isFile)
  }

  @Test
  fun acceptanceSurvivesReopeningThePreferencesFile() = runBlocking {
    store.accept(9_999L)
    assertTrue(store.isAccepted.first())

    scope.cancel()
    scope.coroutineContext[Job]?.join()

    val reopenedScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    try {
      val preferences = dataStore(reopenedScope).data.first()
      assertEquals(
        9_999L,
        preferences[DataStoreLicenseAcceptanceStore.ACCEPTED_AT_KEY],
      )
    } finally {
      reopenedScope.cancel()
    }
  }

  /**
   * Uses an in-memory [DataStore] for the clear mapping because the AndroidX file storage on a
   * Windows host JVM cannot rename over an existing preferences file, so a second real-file write
   * (accept then clear) fails with an environment-only rename error. The file-backed tests above
   * cover the real preference file, including reopening it.
   */
  @Test
  fun clearReturnsToFalse() = runBlocking {
    val store = DataStoreLicenseAcceptanceStore(InMemoryPreferencesDataStore())
    store.accept(1L)
    assertTrue(store.isAccepted.first())

    store.clear()

    assertFalse(store.isAccepted.first())
  }

  private fun dataStore(scope: CoroutineScope): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
      scope = scope,
      produceFile = { File(directory, "ai_setup.preferences_pb") },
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
