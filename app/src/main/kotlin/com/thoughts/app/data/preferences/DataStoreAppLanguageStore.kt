package com.thoughts.app.data.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.settings.AppLanguageStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

/**
 * Stores the app language in its own `app_language` preference file.
 *
 * A separate file keeps the choice independent of `ai_setup`: clearing license acceptance or model
 * setup never resets the language. An absent value maps to [AppLanguage.ENGLISH], so the first
 * launch is English regardless of the device locale.
 */
class DataStoreAppLanguageStore(
  private val dataStore: DataStore<Preferences>,
) : AppLanguageStore {

  override val language: Flow<AppLanguage> =
    dataStore.data
      .catch { error ->
        if (error is IOException) emit(emptyPreferences()) else throw error
      }
      .map { preferences -> AppLanguage.fromCode(preferences[LANGUAGE_CODE_KEY]) }

  override suspend fun set(language: AppLanguage) {
    dataStore.edit { preferences -> preferences[LANGUAGE_CODE_KEY] = language.code }
  }

  override suspend fun clear() {
    dataStore.edit { preferences -> preferences.remove(LANGUAGE_CODE_KEY) }
  }

  companion object {
    /** ISO 639-1 language code of the selected app language. */
    val LANGUAGE_CODE_KEY = stringPreferencesKey("app_language_code")
  }
}
