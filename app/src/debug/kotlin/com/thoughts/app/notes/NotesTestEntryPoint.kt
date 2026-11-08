package com.thoughts.app.notes

import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Debug-only access to the real repositories for instrumented tests.
 *
 * This lives in the `debug` source set so Hilt's variant aggregation registers it in the application
 * component. An `androidTest`-only entry point cannot be cast from the app component and is not used.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface NotesTestEntryPoint {
  fun noteRepository(): NoteRepository

  fun tagRepository(): TagRepository

  fun noteTagRepository(): NoteTagRepository
}
