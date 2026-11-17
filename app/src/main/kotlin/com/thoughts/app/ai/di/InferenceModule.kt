package com.thoughts.app.ai.di

import com.thoughts.app.ai.answering.LlmAskAnswerGenerator
import com.thoughts.app.domain.ai.AskAnswerGenerator
import com.thoughts.app.ai.inference.LiteRtLmEngine
import com.thoughts.app.ai.summarization.AndroidSummaryMetricsLogger
import com.thoughts.app.ai.summarization.LlmSummaryGenerator
import com.thoughts.app.ai.summarization.SummaryMetricsLogger
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.inference.LlmEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the language-model adapter and the summarize generator.
 *
 * Both are application singletons: the loaded engine is reused across prompt sessions and the
 * generator is stateless. The `feature` layer only sees the domain ports.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class InferenceModule {
  @Binds
  @Singleton
  abstract fun bindAskAnswerGenerator(impl: LlmAskAnswerGenerator): AskAnswerGenerator

  @Binds
  @Singleton
  abstract fun bindLlmEngine(impl: LiteRtLmEngine): LlmEngine

  @Binds
  @Singleton
  abstract fun bindSelectionSummaryGenerator(impl: LlmSummaryGenerator): SelectionSummaryGenerator

  @Binds
  @Singleton
  abstract fun bindSummaryMetricsLogger(impl: AndroidSummaryMetricsLogger): SummaryMetricsLogger
}
