package com.thoughts.app.feature.notes

import com.thoughts.app.domain.backup.BackupRepository
import com.thoughts.app.domain.index.ReindexScheduler
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Exposes the notes repositories to Navigation 3 without adding `hilt-navigation-compose`.
 *
 * The shell uses the Navigation 3 basic ViewModel factory recipe; the app obtains this entry point
 * once in `Navigation.kt` and passes the repositories into each factory.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NotesEntryPoint {
  fun backupRepository(): BackupRepository

  fun noteRepository(): NoteRepository

  fun tagRepository(): TagRepository

  fun noteTagRepository(): NoteTagRepository

  fun reindexScheduler(): ReindexScheduler
}
