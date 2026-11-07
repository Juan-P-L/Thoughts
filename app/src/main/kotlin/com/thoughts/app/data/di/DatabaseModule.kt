package com.thoughts.app.data.di

import android.content.Context
import com.thoughts.app.data.objectbox.entity.MyObjectBox
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import io.objectbox.BoxStore
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Marks the dispatcher used for database work. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
  /**
   * The single ObjectBox store for the app. It is built lazily on first injection, which only
   * happens when a later feature first uses a repository.
   */
  @Provides
  @Singleton
  fun provideBoxStore(@ApplicationContext context: Context): BoxStore =
    MyObjectBox.builder().androidContext(context).build()

  @Provides
  @IoDispatcher
  fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}
