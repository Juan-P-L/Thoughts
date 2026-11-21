package com.thoughts.app.feature.ai

import com.thoughts.app.domain.ai.AskAnswerGenerator
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.index.EmbeddingScheduler
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.AiRepository
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.retrieval.HybridRetriever
import com.thoughts.app.domain.retrieval.SemanticRetriever
import com.thoughts.app.domain.retrieval.LexicalRetriever
import com.thoughts.app.domain.setup.AiEngineWarmup
import com.thoughts.app.domain.setup.LicenseAcceptanceStore
import com.thoughts.app.domain.setup.ModelSetup
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Exposes the AI setup ports to the Navigation 3 shell without adding `hilt-navigation-compose`.
 *
 * Every member is a domain type or the compiled `PinnedModelPack` list, so the `feature` package
 * never reaches into `ai` or `data`. The shell resolves this entry point once and passes the values
 * into each entry's `AiSetupViewModel.Factory`.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AiEntryPoint {
  fun libraryReindexer(): com.thoughts.app.domain.index.LibraryReindexer
  fun modelPackRepository(): ModelPackRepository

  fun indexManifestRepository(): IndexManifestRepository

  fun licenseAcceptanceStore(): LicenseAcceptanceStore

  fun modelSetup(): ModelSetup

  fun aiEngineWarmup(): AiEngineWarmup

  fun pinnedModelPacks(): List<PinnedModelPack>

  fun aiRepository(): AiRepository

  fun generatedNoteRepository(): GeneratedNoteRepository

  fun selectionSummaryGenerator(): SelectionSummaryGenerator

  fun askAnswerGenerator(): AskAnswerGenerator

  /** Actual production adapter for scoped real-pipeline instrumentation. */
  fun llmEngine(): com.thoughts.app.domain.inference.LlmEngine

  /** The embedding stage, used by instrumented tests to drive a pass without the editor. */
  fun textEmbedder(): TextEmbedder

  /** Enqueues the same work the editor path enqueues, so tests assert the production seam. */
  fun embeddingScheduler(): EmbeddingScheduler

  /** Reads back the vectors the embedding stage wrote. */
  fun embeddingRepository(): EmbeddingRepository

  /** Seeds a chunked note without going through the chunker. */
  fun chunkRepository(): ChunkRepository

  /**
   * Matches a question to stored chunk embeddings. Exposed so the opt-in device gate exercises the
   * production retrieval graph.
   */
  fun semanticRetriever(): SemanticRetriever

  /** Model-free lexical scores for the later hybrid ranking stage. */
  fun lexicalRetriever(): LexicalRetriever

  /** The ranked, thresholded, note-capped context for one Ask AI question. */
  fun hybridRetriever(): HybridRetriever
}
