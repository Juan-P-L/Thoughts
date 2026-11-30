package com.thoughts.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.thoughts.app.data.preferences.DataStoreAppLanguageStore
import com.thoughts.app.data.preferences.DataStoreLicenseAcceptanceStore
import com.thoughts.app.domain.settings.AppLanguageStore
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Small preference stores for AI setup and the app language. The files are
 * `ai_setup.preferences_pb` and `app_language.preferences_pb`; no ObjectBox table, entity, or schema
 * change is involved.
 *
 * The two preference files stay separate so clearing license acceptance or model setup never resets
 * the owner's language choice.
 */
@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {

  private const val AI_SETUP_PREFERENCES = "ai_setup"
  private const val APP_LANGUAGE_PREFERENCES = "app_language"

  @Provides
  @Singleton
  fun provideAiSetupDataStore(@ApplicationContext context: Context): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
      scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
      produceFile = { context.preferencesDataStoreFile(AI_SETUP_PREFERENCES) },
    )

  @Provides
  @Singleton
  fun provideLicenseAcceptanceStore(
    dataStore: DataStore<Preferences>,
  ): LicenseAcceptanceStore = DataStoreLicenseAcceptanceStore(dataStore)

  @Provides
  @Singleton
  @AppLanguagePreferences
  fun provideAppLanguageDataStore(
    @ApplicationContext context: Context,
  ): DataStore<Preferences> =
    PreferenceDataStoreFactory.create(
      scope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
      produceFile = { context.preferencesDataStoreFile(APP_LANGUAGE_PREFERENCES) },
    )

  @Provides
  @Singleton
  fun provideAppLanguageStore(
    @AppLanguagePreferences dataStore: DataStore<Preferences>,
  ): AppLanguageStore = DataStoreAppLanguageStore(dataStore)
}

/** Marks the small app-language preference file, kept separate from the `ai_setup` file. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class AppLanguagePreferences
