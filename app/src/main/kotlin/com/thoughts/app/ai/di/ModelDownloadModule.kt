package com.thoughts.app.ai.di

import android.content.Context
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.download.HttpUrlConnectionModelPackHttpClient
import com.thoughts.app.ai.download.ModelPackFileStore
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.ai.download.RetryPolicy
import com.thoughts.app.domain.download.ModelPackHttpClient
import com.thoughts.app.domain.model.PinnedModelPack
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt graph for the download engine.
 *
 * The shell resolves `AiEntryPoint` at startup, which constructs `ModelSetupCoordinator` and this
 * graph. `FileModelPackFileStore.forContext` may therefore create the app-private `models/` directory
 * through `getExternalFilesDir`; nothing else happens: no client request, download, or model load
 * starts until `ModelSetupCoordinator.downloadAll()` is called after license acceptance.
 */
@Module
@InstallIn(SingletonComponent::class)
object ModelDownloadModule {

  @Provides
  @Singleton
  fun providePinnedManifest(): List<PinnedModelPack> = PinnedModelPacks.PRODUCTION

  @Provides
  @Singleton
  fun provideDownloadClock(): () -> Long = { System.currentTimeMillis() }

  @Provides
  @Singleton
  fun provideModelPackHttpClient(): ModelPackHttpClient = HttpUrlConnectionModelPackHttpClient()

  @Provides
  @Singleton
  fun provideModelPackFileStore(@ApplicationContext context: Context): ModelPackFileStore =
    FileModelPackFileStore.forContext(context)

  @Provides
  @Singleton
  fun provideRetryPolicy(): RetryPolicy = RetryPolicy()
}
