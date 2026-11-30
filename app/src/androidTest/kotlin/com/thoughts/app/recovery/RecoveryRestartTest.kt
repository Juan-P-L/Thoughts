package com.thoughts.app.recovery

import android.content.Context
import android.os.Process
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.domain.model.*
import com.thoughts.app.notes.notesRepository
import com.thoughts.app.notes.RecoveryTestEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Two independent instrumentation invocations, separated by host force-stop. No model loads. */
@RunWith(AndroidJUnit4::class)
class RecoveryRestartTest {
  @Test fun restartRecovery(): Unit = runBlocking {
    val phase = InstrumentationRegistry.getArguments().getString("recoveryPhase")
    assumeTrue(phase == "seed" || phase == "verify")
    val context = ApplicationProvider.getApplicationContext<Context>()
    val prefs = context.getSharedPreferences("recovery-test-fixture", Context.MODE_PRIVATE)
    val notes = notesRepository()
    val entry = EntryPointAccessors.fromApplication(context, RecoveryTestEntryPoint::class.java)
    if (phase == "seed") {
      // Finish any startup pass before creating the persisted interrupted fixture.
      delay(1000)
      val note = notes.create(Note(title="Restart fixture", bodyMarkdown="The local recovery fact is Friday.",
        origin=NoteOrigin.USER, createdAt=123, updatedAt=456, indexState=IndexState.INDEXING))
      assertTrue(prefs.edit().putLong("id",note.id).putInt("pid", Process.myPid()).commit())
      assertEquals(IndexState.INDEXING, notes.get(note.id)!!.indexState)
      println("RECOVERY_SEEDED pid=${Process.myPid()} id=${note.id}")
    } else {
      val id = prefs.getLong("id",0)
      assertTrue(id > 0)
      assertNotEquals(prefs.getInt("pid",0), Process.myPid())
      try {
        // Application startup owns the request: this test never calls request().
        withTimeout(15000) {
          while (notes.get(id)?.indexState !in setOf(IndexState.CHUNKED, IndexState.INDEXED)) delay(100)
        }
        val note = notes.get(id)!!
        assertEquals("The local recovery fact is Friday.", note.bodyMarkdown)
        assertEquals(456L,note.updatedAt)
        assertTrue(entry.chunkRepository().getForNote(id).isNotEmpty())
        val edited = notes.update(note.copy(title="Readable and editable", updatedAt=789))
        assertEquals("Readable and editable",notes.get(edited.id)!!.title)
        println("RECOVERY_VERIFIED oldPid=${prefs.getInt("pid",0)} newPid=${Process.myPid()} id=$id")
      } finally {
        notes.purge(id)
        assertNull(notes.get(id))
        prefs.edit().clear().commit()
        println("RECOVERY_FIXTURE_CLEANED")
      }
    }
  }
}
