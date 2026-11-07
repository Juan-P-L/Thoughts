package com.thoughts.app.notes

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thoughts.app.domain.repository.NoteRepository
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking

/**
 * Instrumented-test access to the real repository. Hilt's application component is the same one the
 * app uses, so cleanup through this entry point also notifies the running NotesViewModel.
 */
fun notesRepository(): NoteRepository =
  EntryPointAccessors.fromApplication(
    ApplicationProvider.getApplicationContext<Context>(),
    NotesTestEntryPoint::class.java,
  ).noteRepository()

/** Removes active and soft-deleted notes so every test starts from an empty library. */
fun clearNotes() {
  runBlocking {
    val repository = notesRepository()
    repository.purgeDeletedBefore(Long.MAX_VALUE)
    repository.listActive().forEach { note -> repository.purge(note.id) }
  }
}
