package com.thoughts.app.feature.notes

import com.thoughts.app.domain.repository.NoteRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Exposes the note repository to Navigation 3 without adding `hilt-navigation-compose`.
 *
 * The shell uses the Navigation 3 basic ViewModel factory recipe; the app obtains this entry point
 * once in `Navigation.kt` and passes the repository into each factory.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NotesEntryPoint {
  fun noteRepository(): NoteRepository
}
