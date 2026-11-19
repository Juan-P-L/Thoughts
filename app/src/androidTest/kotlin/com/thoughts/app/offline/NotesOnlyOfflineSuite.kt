package com.thoughts.app.offline

import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.AiSetupTest
import com.thoughts.app.ai.download.ModelPackHttpTestObserver
import com.thoughts.app.ai.inference.NativeLlmTestObserver
import com.thoughts.app.notes.HomeSearchTest
import com.thoughts.app.notes.NoteEditorCrudTest
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.ClassRule
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.junit.runners.Suite

/** Reuses persistent production-UI checks; opt-in avoids duplicating the default device suite. */
@RunWith(Suite::class)
@Suite.SuiteClasses(NoteEditorCrudTest::class, HomeSearchTest::class, AiSetupTest::class)
class NotesOnlyOfflineSuite {
  companion object {
    private val attempts = AtomicInteger()
    private val nativeCalls = AtomicInteger()
    @ClassRule @JvmField val offline = object : ExternalResource() {
      override fun before() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("thoughtsNotesOnly") == "1")
        val context = ApplicationProvider.getApplicationContext<Context>()
        assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
        assertNull(context.getSystemService(ConnectivityManager::class.java).activeNetwork)
        attempts.set(0); nativeCalls.set(0)
        ModelPackHttpTestObserver.onRequest = { attempts.incrementAndGet(); throw AssertionError("Implicit HTTP in Notes-Only flow") }
        NativeLlmTestObserver.onCall = { _, _, _ -> nativeCalls.incrementAndGet(); throw AssertionError("Native generation in Notes-Only flow") }
      }
      override fun after() {
        try {
          assertEquals(0, attempts.get()); assertEquals(0, nativeCalls.get())
          Log.i("OfflineNotesOnly", "NOTES_ONLY_PASS http_attempts=0 native_calls=0")
        } finally { ModelPackHttpTestObserver.onRequest = null; NativeLlmTestObserver.onCall = null }
      }
    }
  }
}
