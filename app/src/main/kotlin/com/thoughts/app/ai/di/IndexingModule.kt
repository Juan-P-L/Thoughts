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
import android.content.Context
import com.thoughts.app.ai.indexing.*
import com.thoughts.app.ai.download.ModelPackDownloader
import com.thoughts.app.domain.index.IndexRecovery
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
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
    checkpoint: ReindexCheckpoint,
  ): LibraryReindexer = LibraryReindexCoordinator(
    scope, notes, manifest, stages, preflight::isAvailable, chunk::invoke, embed::invoke, checkpoint = checkpoint,
  )
  @Provides @Singleton
  fun provideCheckpoint(@ApplicationContext context: Context): ReindexCheckpoint =
    FileReindexCheckpoint(File(context.filesDir, "index-rebuild.pending"))

  @Provides @Singleton
  fun provideRecovery(
    @ApplicationScope scope: CoroutineScope,
    notes: NoteRepository, chunks: ChunkRepository, embeddings: EmbeddingRepository,
    manifests: IndexManifestRepository, stages: IndexStageRunner, chunker: NoteChunker,
    pins: List<PinnedModelPack>, packs: ModelPackRepository, downloader: ModelPackDownloader,
    preflight: EmbeddingPackPreflight, chunk: IndexNoteUseCase, embed: EmbedNoteUseCase,
    checkpoint: ReindexCheckpoint, full: LibraryReindexer,
  ): IndexRecovery {
    val pass = IndexRecoveryPass(notes, chunks, embeddings, manifests, stages, chunker,
      pins.first { it.role == ModelPackRole.EMBEDDING }.version,
      verifyPacks = {
        for (role in ModelPackRole.entries) {
          if (packs.getByRole(role)?.state == ModelPackState.INSTALLED) downloader.verifyInstalled(role)
        }
      }, available = preflight::isAvailable, chunk = chunk::invoke, embed = embed::invoke,
      checkpoint = checkpoint, full = full)
    return IndexRecoveryCoordinator(CoroutineScope(scope.coroutineContext + Dispatchers.IO), pass::run)
  }

  @Provides fun provideMutationGate(stages: IndexStageRunner): com.thoughts.app.domain.index.IndexMutationGate = stages
  @Provides @Singleton
  fun provideStages(notes: NoteRepository, manifests: IndexManifestRepository, pins: List<PinnedModelPack>): IndexStageRunner {
    val guard = IndexVersionGuard(notes, manifests, pins.first { it.role == ModelPackRole.EMBEDDING }.version)
    return IndexStageRunner(guard::invalidateOldVersions)
  }}
