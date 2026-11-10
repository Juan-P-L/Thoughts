package com.thoughts.app.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import com.thoughts.app.data.preferences.DataStoreLicenseAcceptanceStore
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Small preference store for AI setup. The file is `ai_setup.preferences_pb`; no ObjectBox table,
 * entity, or schema change is involved.
 */
@Module
@InstallIn(SingletonComponent::class)
object PreferencesModule {

  private const val AI_SETUP_PREFERENCES = "ai_setup"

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
}
