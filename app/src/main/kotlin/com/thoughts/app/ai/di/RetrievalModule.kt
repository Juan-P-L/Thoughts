package com.thoughts.app.ai.di

import com.thoughts.app.ai.retrieval.EmbeddingSemanticRetriever
import com.thoughts.app.domain.retrieval.SemanticRetriever
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Binds the semantic retrieval port to its ObjectBox implementation.
 *
 * The implementation is `@Singleton` and is only constructed when a caller asks for the port, so
 * this module adds nothing to the startup graph.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RetrievalModule {

  @Binds
  @Singleton
  abstract fun bindSemanticRetriever(
    retriever: EmbeddingSemanticRetriever,
  ): SemanticRetriever
}
