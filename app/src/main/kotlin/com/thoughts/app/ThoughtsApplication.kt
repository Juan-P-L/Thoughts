package com.thoughts.app

import android.app.Application
import com.thoughts.app.ai.di.ApplicationScope
import com.thoughts.app.domain.index.IndexRecovery
import dagger.Lazy
import dagger.hilt.android.HiltAndroidApp
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@HiltAndroidApp
class ThoughtsApplication : Application() {
  @Inject lateinit var recovery: Lazy<IndexRecovery>
  @Inject @ApplicationScope lateinit var scope: CoroutineScope
  override fun onCreate() {
    super.onCreate()
    scope.launch(Dispatchers.IO) {
      try { recovery.get().request() } catch (_: Exception) { /* Keep Notes available. */ }
    }
  }
}
