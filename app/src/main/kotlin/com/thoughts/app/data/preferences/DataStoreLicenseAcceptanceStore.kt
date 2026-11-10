package com.thoughts.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Stores the Gemma Terms acceptance timestamp in the app's `ai_setup` preference file. The value is
 * a plain local preference (not sensitive, excluded from Auto Backup because backups are disabled).
 */
class DataStoreLicenseAcceptanceStore(
  private val dataStore: DataStore<Preferences>,
) : LicenseAcceptanceStore {

  override val isAccepted: Flow<Boolean> =
    dataStore.data
      .catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
      }
      .map { preferences -> preferences[ACCEPTED_AT_KEY] != null }

  override suspend fun accept(acceptedAtMillis: Long) {
    dataStore.edit { preferences -> preferences[ACCEPTED_AT_KEY] = acceptedAtMillis }
  }

  override suspend fun clear() {
    dataStore.edit { preferences -> preferences.remove(ACCEPTED_AT_KEY) }
  }

  companion object {
    /** Epoch milliseconds at which the user accepted the Gemma Terms of Use. */
    val ACCEPTED_AT_KEY = longPreferencesKey("gemma_terms_accepted_at")
  }
}
