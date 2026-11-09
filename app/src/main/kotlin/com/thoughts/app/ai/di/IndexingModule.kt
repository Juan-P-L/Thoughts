package com.thoughts.app.ai.di

import com.thoughts.app.ai.indexing.InProcessReindexScheduler
import com.thoughts.app.ai.indexing.IndexNoteUseCase
import com.thoughts.app.ai.indexing.NoteChunker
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
    @ApplicationScope scope: CoroutineScope,
  ): ReindexScheduler = InProcessReindexScheduler(scope) { noteId -> useCase(noteId) }
}
