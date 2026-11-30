package com.thoughts.app.ai.di

import com.thoughts.app.ai.retrieval.EmbeddingSemanticRetriever
import com.thoughts.app.ai.retrieval.ChunkLexicalRetriever
import com.thoughts.app.ai.retrieval.WeightedHybridRetriever
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.LexicalCorpusRepository
import com.thoughts.app.domain.retrieval.HybridRetriever
import com.thoughts.app.domain.retrieval.LexicalRetriever
import com.thoughts.app.domain.retrieval.SemanticRetriever
import dagger.Binds
import dagger.Module
import dagger.Provides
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
  companion object {
    @Provides
    @Singleton
    fun provideLexicalRetriever(
      corpus: LexicalCorpusRepository,
      manifests: IndexManifestRepository,
    ): LexicalRetriever = ChunkLexicalRetriever(corpus, manifests)
  }

  @Binds
  @Singleton
  abstract fun bindSemanticRetriever(
    retriever: EmbeddingSemanticRetriever,
  ): SemanticRetriever

  @Binds
  @Singleton
  abstract fun bindHybridRetriever(
    retriever: WeightedHybridRetriever,
  ): HybridRetriever
}
