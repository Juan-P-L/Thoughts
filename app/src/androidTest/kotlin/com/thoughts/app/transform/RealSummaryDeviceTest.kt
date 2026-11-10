package com.thoughts.app.transform

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.seedInstalledLlmPack
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.domain.ai.SummarySource
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in real-Gemma generation test.
 *
 * Normal runs skip it twice over: without `-e thoughtsRealModel 1` and without the pinned model file
 * on the device. It never downloads anything. When the file is present it runs the real generator on
 * two short notes, asserts a non-blank Markdown result and logs `first_token_ms`, `elapsed_ms`,
 * `source_count` and the model version. Emulator timing is not a reference-device benchmark.
 *
 * Provision the file with:
 * ```
 * adb push <local>/gemma3-1b-it-int4.litertlm \
 *   /sdcard/Android/data/com.thoughts.app/files/models/gemma3-1b-it-int4.litertlm
 * ```
 */
@RunWith(AndroidJUnit4::class)
class RealSummaryDeviceTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val entryPoint: AiEntryPoint =
    EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)

  @Before
  fun requireOptIn() {
    assumeTrue(
      "Set -e thoughtsRealModel 1 to run the real model test",
      InstrumentationRegistry.getArguments().getString(ARG_REAL_MODEL) == "1",
    )
  }

  @After
  fun cleanUp() {
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun summarizesTwoNotesAndRecordsFirstTokenLatency() = runBlocking {
    clearLibrary()
    clearAiSetup()

    val pinned = entryPoint.pinnedModelPacks().first { it.role == ModelPackRole.LLM }
    val modelFile = File(FileModelPackFileStore.forContext(context).finalPath(pinned.fileName))
    assumeTrue(
      "Pinned model file is not provisioned at ${modelFile.absolutePath}",
      modelFile.isFile && modelFile.length() == pinned.sizeBytes,
    )

    val first = seedNote("Real summary A", "The team will ship the offline summary in May.")
    val second = seedNote("Real summary B", "The launch review is on Friday and needs two demos.")
    seedInstalledLlmPack()

    val request =
      SummaryRequest(
        sources =
          listOf(
            SummarySource(first.id, first.title, first.bodyMarkdown),
            SummarySource(second.id, second.title, second.bodyMarkdown),
          ),
        language = "en",
      )

    val events = entryPoint.selectionSummaryGenerator().generate(request).toList()
    val completed = events.filterIsInstance<SummaryEvent.Completed>().single()

    assertTrue("The model returned a blank summary", completed.markdown.isNotBlank())

    val line =
      "model_version=${pinned.version} first_token_ms=${completed.firstTokenMillis} " +
        "elapsed_ms=${completed.elapsedMillis} source_count=${request.sources.size} " +
        "result_chars=${completed.markdown.length}"
    Log.i(TAG, line)
    println("$TAG $line")
  }

  private suspend fun seedNote(title: String, body: String): Note =
    notesRepository().create(
      Note(
        title = title,
        bodyMarkdown = body,
        origin = NoteOrigin.USER,
        createdAt = 1_000,
        updatedAt = 1_000,
        indexState = IndexState.NOT_INDEXED,
      ),
    )

  private companion object {
    const val TAG = "RealSummaryDevice"
    const val ARG_REAL_MODEL = "thoughtsRealModel"
  }
}
