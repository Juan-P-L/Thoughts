package com.thoughts.app.ai.di

import android.content.Context
import com.thoughts.app.ai.embedding.EmbeddingInputFormatter
import com.thoughts.app.ai.embedding.MediaPipeTextEmbedder
import com.thoughts.app.ai.indexing.EmbedNoteUseCase
import com.thoughts.app.ai.work.EmbeddingWorker
import com.thoughts.app.ai.work.WorkManagerEmbeddingScheduler
import com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID
import com.thoughts.app.domain.embedding.TextEmbedder
import com.thoughts.app.domain.index.EmbeddingScheduler
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

/**
 * Hilt graph for the embedding stage.
 *
 * The embedder itself is `@Singleton` and lazy: nothing constructs it until an embedding pass runs,
 * and its native handle is created only after the installed pack matches the compiled pin. The
 * scheduler is a thin WorkManager adapter, so constructing it at startup starts no work.
 */
@Module
@InstallIn(SingletonComponent::class)
object EmbeddingModule {

  @Provides
  @Singleton
  fun provideEmbeddingInputFormatter(): EmbeddingInputFormatter = EmbeddingInputFormatter()

  @Provides
  @Singleton
  fun provideTextEmbedder(embedder: MediaPipeTextEmbedder): TextEmbedder = embedder

  @Provides
  @Singleton
  fun provideEmbedNoteUseCase(
    noteRepository: NoteRepository,
    chunkRepository: ChunkRepository,
    embeddingRepository: EmbeddingRepository,
    indexManifestRepository: IndexManifestRepository,
    textEmbedder: TextEmbedder,
    pinnedPacks: List<PinnedModelPack>,
  ): EmbedNoteUseCase =
    EmbedNoteUseCase(
      noteRepository = noteRepository,
      chunkRepository = chunkRepository,
      embeddingRepository = embeddingRepository,
      indexManifestRepository = indexManifestRepository,
      textEmbedder = textEmbedder,
      // The manifest marker comes from the compiled pin; the row model id stays the model family.
      embeddingModelVersion =
        pinnedPacks.firstOrNull { it.role == ModelPackRole.EMBEDDING }?.version
          ?: EMBEDDING_MODEL_ID,
    )

  @Provides
  @Singleton
  fun provideEmbeddingScheduler(@ApplicationContext context: Context): EmbeddingScheduler =
    WorkManagerEmbeddingScheduler(context)
}
