package com.thoughts.app.ai.di

import com.thoughts.app.ai.setup.InstalledPackEngineWarmup
import com.thoughts.app.ai.setup.ModelSetupCoordinator
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.ModelSetup
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the AI setup ports. Both implementations are application singletons: the download session
 * must outlive the setup screen, and the warm-up phase is process-wide.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class AiSetupModule {
  @Binds
  @Singleton
  abstract fun bindModelSetup(impl: ModelSetupCoordinator): ModelSetup

  @Binds
  @Singleton
  abstract fun bindAiEngineWarmup(impl: InstalledPackEngineWarmup): AiEngineWarmup
}
