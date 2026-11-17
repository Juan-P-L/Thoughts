package com.thoughts.app.ai.di

import com.thoughts.app.ai.indexing.InProcessReindexScheduler
import com.thoughts.app.ai.indexing.IndexStageRunner
import com.thoughts.app.ai.indexing.EmbedNoteUseCase
import com.thoughts.app.ai.indexing.LibraryReindexCoordinator
import com.thoughts.app.ai.work.EmbeddingPackPreflight
import com.thoughts.app.domain.index.LibraryReindexer
import com.thoughts.app.ai.indexing.IndexNoteUseCase
import com.thoughts.app.ai.indexing.IndexOutcome
import com.thoughts.app.ai.indexing.NoteChunker
import com.thoughts.app.domain.index.EmbeddingScheduler
import com.thoughts.app.domain.index.ReindexScheduler
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.NoteRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/** Marks the application-lifetime coroutine scope used by long-lived, in-process work. */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class ApplicationScope

@Module
@InstallIn(SingletonComponent::class)
object IndexingModule {

  @Provides
  @Singleton
  @ApplicationScope
  fun provideApplicationScope(): CoroutineScope =
    CoroutineScope(SupervisorJob() + Dispatchers.Default)

  @Provides
  @Singleton
  fun provideNoteChunker(): NoteChunker = NoteChunker()

  @Provides
  @Singleton
  fun provideIndexNoteUseCase(
    noteRepository: NoteRepository,
    chunkRepository: ChunkRepository,
    indexManifestRepository: IndexManifestRepository,
    chunker: NoteChunker,
  ): IndexNoteUseCase =
    IndexNoteUseCase(
      noteRepository = noteRepository,
      chunkRepository = chunkRepository,
      indexManifestRepository = indexManifestRepository,
      chunker = chunker,
    )

  @Provides
  @Singleton
  fun provideReindexScheduler(
    useCase: IndexNoteUseCase,
    stages: IndexStageRunner,
    embeddingScheduler: EmbeddingScheduler,
    @ApplicationScope scope: CoroutineScope,
  ): ReindexScheduler =
    InProcessReindexScheduler(scope) { noteId ->
      // Chunking and embedding stay separate stages: only a note whose chunks are current is
      // handed to the embedding worker, and a blank body never reaches it.
      val result = stages.run { useCase(noteId) }
      if (result.outcome == IndexOutcome.CHUNKED) embeddingScheduler.embedNote(noteId)
    }
  @Provides
  @Singleton
  fun provideLibraryReindexer(
    @ApplicationScope scope: CoroutineScope,
    notes: NoteRepository,
    manifest: IndexManifestRepository,
    stages: IndexStageRunner,
    preflight: EmbeddingPackPreflight,
    chunk: IndexNoteUseCase,
    embed: EmbedNoteUseCase,
  ): LibraryReindexer = LibraryReindexCoordinator(
    scope, notes, manifest, stages, preflight::isAvailable, chunk::invoke, embed::invoke,
  )
}
