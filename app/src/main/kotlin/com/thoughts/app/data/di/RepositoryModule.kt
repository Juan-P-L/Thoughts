package com.thoughts.app.data.di

import com.thoughts.app.data.backup.ObjectBoxBackupRepository
import com.thoughts.app.data.repository.AiRepositoryImpl
import com.thoughts.app.data.repository.ChunkRepositoryImpl
import com.thoughts.app.data.repository.EmbeddingRepositoryImpl
import com.thoughts.app.data.repository.GeneratedNoteRepositoryImpl
import com.thoughts.app.data.repository.IndexManifestRepositoryImpl
import com.thoughts.app.data.repository.ObjectBoxLexicalCorpusRepository
import com.thoughts.app.data.repository.ModelPackRepositoryImpl
import com.thoughts.app.data.repository.NoteRepositoryImpl
import com.thoughts.app.data.repository.NoteTagRepositoryImpl
import com.thoughts.app.data.repository.TagRepositoryImpl
import com.thoughts.app.domain.repository.AiRepository
import com.thoughts.app.domain.ai.GeneratedNoteRepository
import com.thoughts.app.domain.backup.BackupRepository
import com.thoughts.app.domain.repository.ChunkRepository
import com.thoughts.app.domain.repository.EmbeddingRepository
import com.thoughts.app.domain.repository.IndexManifestRepository
import com.thoughts.app.domain.repository.LexicalCorpusRepository
import com.thoughts.app.domain.repository.ModelPackRepository
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryModule {
  @Binds
  @Singleton
  abstract fun bindLexicalCorpusRepository(impl: ObjectBoxLexicalCorpusRepository): LexicalCorpusRepository

  @Binds
  @Singleton
  abstract fun bindBackupRepository(impl: ObjectBoxBackupRepository): BackupRepository

  @Binds
  @Singleton
  abstract fun bindNoteRepository(impl: NoteRepositoryImpl): NoteRepository

  @Binds
  @Singleton
  abstract fun bindTagRepository(impl: TagRepositoryImpl): TagRepository

  @Binds
  @Singleton
  abstract fun bindNoteTagRepository(impl: NoteTagRepositoryImpl): NoteTagRepository

  @Binds
  @Singleton
  abstract fun bindChunkRepository(impl: ChunkRepositoryImpl): ChunkRepository

  @Binds
  @Singleton
  abstract fun bindEmbeddingRepository(impl: EmbeddingRepositoryImpl): EmbeddingRepository

  @Binds
  @Singleton
  abstract fun bindAiRepository(impl: AiRepositoryImpl): AiRepository

  @Binds
  @Singleton
  abstract fun bindGeneratedNoteRepository(
    impl: GeneratedNoteRepositoryImpl,
  ): GeneratedNoteRepository

  @Binds
  @Singleton
  abstract fun bindModelPackRepository(impl: ModelPackRepositoryImpl): ModelPackRepository

  @Binds
  @Singleton
  abstract fun bindIndexManifestRepository(
    impl: IndexManifestRepositoryImpl,
  ): IndexManifestRepository
}
