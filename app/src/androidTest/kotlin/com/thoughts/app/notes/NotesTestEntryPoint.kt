package com.thoughts.app.notes

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking

/**
 * Instrumented-test access to the real repositories. Hilt's application component is the same one the
 * app uses, so cleanup and seeding through this entry point notify the running ViewModels.
 */
private fun testEntryPoint(): NotesTestEntryPoint =
  EntryPointAccessors.fromApplication(
    ApplicationProvider.getApplicationContext<Context>(),
    NotesTestEntryPoint::class.java,
  )

fun notesRepository(): NoteRepository = testEntryPoint().noteRepository()

fun tagRepository(): TagRepository = testEntryPoint().tagRepository()

fun noteTagRepository(): NoteTagRepository = testEntryPoint().noteTagRepository()

/**
 * Removes every note (including soft-deleted rows) and every tag. Deleting tags also removes any
 * note-tag links left behind by the note purge, so every notes/tag test starts from an empty library.
 */
fun clearLibrary() {
  runBlocking {
    val notes = notesRepository()
    notes.purgeDeletedBefore(Long.MAX_VALUE)
    notes.listActive().forEach { note -> notes.purge(note.id) }
    val tags = tagRepository()
    tags.listAll().forEach { tag -> tags.delete(tag.id) }
  }
}
