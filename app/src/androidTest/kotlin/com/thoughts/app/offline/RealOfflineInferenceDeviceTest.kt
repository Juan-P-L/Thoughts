package com.thoughts.app.offline

import android.content.Context
import android.net.ConnectivityManager
import android.provider.Settings
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.download.ModelPackHttpTestObserver
import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.indexing.IndexNoteUseCase
import com.thoughts.app.ai.indexing.NoteChunker
import com.thoughts.app.ai.indexing.IndexOutcome
import com.thoughts.app.ai.indexing.EmbedOutcome
import com.thoughts.app.ai.inference.NativeLlmTestObserver
import com.thoughts.app.ai.prompting.AskPrompt
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.toList
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Offline execution/privacy only. Original bilingual semantic acceptance assertions are unchanged. */
@RunWith(AndroidJUnit4::class)
class RealOfflineInferenceDeviceTest {
  @Test fun realGuardedOperation(): Unit = runBlocking {
    val args = InstrumentationRegistry.getArguments()
    assumeTrue(args.getString("thoughtsRealOffline") == "1")
    val mode = requireNotNull(args.getString("guardMode"))
    val context = ApplicationProvider.getApplicationContext<Context>()
    assertEquals(1, Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON))
    assertEquals(0, Settings.Global.getInt(context.contentResolver, "wifi_on"))
    assertEquals(0, Settings.Global.getInt(context.contentResolver, "mobile_data"))
    assertNull("Actual connectivity must be absent", context.getSystemService(ConnectivityManager::class.java).activeNetwork)
    // Graph construction and fixture metadata perform no model initialization.
    val ai = EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)
    val notes = notesRepository()
    val packs = ai.modelPackRepository()
    val originalPacks = packs.listAll()
    val originalManifest = ai.indexManifestRepository().get()
    val created = mutableListOf<Long>()
    val httpAttempts = AtomicInteger()
    val nativeSends = AtomicInteger()
    val askBoundaries = AtomicInteger()
    val operation = java.util.concurrent.atomic.AtomicReference("summary")
    val expectedId = java.util.concurrent.atomic.AtomicLong()
    val summary = SummaryRequest(listOf(SummarySource(90001, "Offline synthetic", "The launch review is on Friday and needs two demos.")), "en")
    val question = AskRequest("When is the launch review?", "en")
    for (pin in ai.pinnedModelPacks()) {
      val file = File(FileModelPackFileStore.forContext(context).finalPath(pin.fileName))
      assertTrue("Provision exact cached pack ${pin.version}", file.isFile && file.length() == pin.sizeBytes)
      packs.upsert(pin.toModelPack(ModelPackState.INSTALLED, 1000))
    }
    if (mode == "cold-failure") packs.getByRole(ModelPackRole.LLM)?.let { packs.delete(it.id) }
    ModelPackHttpTestObserver.onRequest = { httpAttempts.incrementAndGet(); throw AssertionError("Unexpected app-owned HTTP request") }
    NativeLlmTestObserver.onCall = { stage, _, prompt ->
      if (stage == "sendMessageAsync") {
        nativeSends.incrementAndGet()
        if (operation.get() == "ask") {
          assertTrue("Actual native request must contain the retrieved note identity", prompt?.contains("\"note_id\":${expectedId.get()}") == true)
          assertTrue("Actual native request must contain nonempty supplied context", prompt?.contains("The launch review is on Friday") == true)
          askBoundaries.incrementAndGet()
        }
      }
    }
    try {
      java.security.SecureRandom().nextBytes(ByteArray(32)); java.util.UUID.randomUUID()
      NativeNetworkGuard.load(); assertEquals(0, NativeNetworkGuard.prepare())
      Log.i(TAG, "PREPARING mode=$mode")
      val installed = NativeNetworkGuard.install()
      Log.i(TAG, "INSTALLED $installed mode=$mode")
      assertTrue(installed.contains("tsync=0 errno=0 "))
      withTimeout(300_000) {
        if (mode == "cold-failure") {
          val failed = ai.selectionSummaryGenerator().generate(summary).toList()
          assertEquals(SummaryFailure.MODEL_UNAVAILABLE, failed.filterIsInstance<SummaryEvent.Failed>().single().reason)
          assertEquals(0, nativeSends.get())
          Log.i(TAG, "COLD_LLM_FAILURE typed=true native_sends=0")
        } else if (mode == "success") {
          val completed = ai.selectionSummaryGenerator().generate(summary).toList().filterIsInstance<SummaryEvent.Completed>().single()
          assertTrue(completed.markdown.isNotBlank()); assertTrue(nativeSends.get() > 0)
          Log.i(TAG, "SUMMARY_COMPLETED chars=${completed.markdown.length} native_sends=${nativeSends.get()}")
        } else if (mode == "cancel-summary") {
          val deltas = AtomicInteger(); val completions = AtomicInteger()
          val collector = launch {
            ai.selectionSummaryGenerator().generate(summary).collect {
              if (it is SummaryEvent.Completed) completions.incrementAndGet()
              if (it is SummaryEvent.Delta) { deltas.incrementAndGet(); cancel("Explicit test cancellation after native delta") }
            }
          }
          collector.join(); assertTrue(collector.isCancelled); assertTrue(deltas.get() > 0); assertEquals(0, completions.get())
          val recovery = ai.selectionSummaryGenerator().generate(summary).toList().filterIsInstance<SummaryEvent.Completed>().single()
          assertTrue(recovery.markdown.isNotBlank())
          Log.i(TAG, "SUMMARY_CANCELLED delta_seen=true cleanup_joined=true recovery_completed=true")
        }
        if (mode in setOf("success", "cancel-ask", "cold-failure")) {
          val note = notes.create(Note(title = "Offline launch", bodyMarkdown = "The launch review is on Friday and needs two demos.", origin = NoteOrigin.USER, createdAt = 1000, updatedAt = 1000, indexState = IndexState.NOT_INDEXED))
          created += note.id; expectedId.set(note.id)
          val chunk = IndexNoteUseCase(notes, ai.chunkRepository(), ai.indexManifestRepository(), NoteChunker())
          assertEquals(IndexOutcome.CHUNKED, chunk(note.id).outcome)
          val embed = EmbeddingModule.provideEmbedNoteUseCase(notes, ai.chunkRepository(), ai.embeddingRepository(), ai.indexManifestRepository(), ai.textEmbedder(), ai.pinnedModelPacks())
          assertEquals(EmbedOutcome.INDEXED, embed(note.id).outcome)
          ai.chunkRepository().getForNote(note.id).forEach {
            val vector = ai.embeddingRepository().getByChunkAndModel(it.id, "embeddinggemma-300m")!!.vector
            assertEquals(768, vector.size); assertTrue(vector.all { it.isFinite() })
          }
          val contextHits = ai.hybridRetriever().search(question.question).hits
          assertTrue(contextHits.any { it.noteId == expectedId.get() && it.text.isNotBlank() })
          Log.i(TAG, "RETRIEVAL_CONTEXT nonempty=true document_embeddings=true query_embeddings=true source_identity=true")
          operation.set("ask")
          if (mode == "cold-failure") {
            val events = ai.askAnswerGenerator().generate(question).toList()
            assertTrue(events.contains(AskEvent.Stage(AskStage.GENERATING)))
            assertEquals(AskFailure.UNAVAILABLE, events.filterIsInstance<AskEvent.Failed>().single().reason)
            assertEquals(0, nativeSends.get())
            Log.i(TAG, "COLD_ASK_FAILURE typed=true supplied_context=true native_sends=0")
          } else {
            if (mode == "cancel-ask") {
              val deltas = AtomicInteger(); val completions = AtomicInteger()
              val collector = launch {
                ai.askAnswerGenerator().generate(question).collect {
                  if (it is AskEvent.Completed) completions.incrementAndGet()
                  if (it is AskEvent.Delta) { deltas.incrementAndGet(); cancel("Explicit test cancellation after native delta") }
                }
              }
              collector.join(); assertTrue(collector.isCancelled); assertTrue(deltas.get() > 0); assertEquals(0, completions.get())
              Log.i(TAG, "ASK_CANCELLED delta_seen=true cleanup_joined=true")
            }
            val events = ai.askAnswerGenerator().generate(question).toList()
            assertTrue(events.contains(AskEvent.Stage(AskStage.GENERATING)))
            val completed = events.filterIsInstance<AskEvent.Completed>().single()
            assertTrue(completed.markdown.isNotBlank()); assertTrue(askBoundaries.get() > 0)
            if (completed.markdown == AskPrompt.refusal(question.language)) assertTrue(completed.sources.isEmpty())
            else assertTrue(completed.sources.any { it.noteId == expectedId.get() })
            Log.i(TAG, "ASK_COMPLETED chars=${completed.markdown.length} native_context=true recovery=${mode == "cancel-ask"}")
          }
        }
      }
      assertEquals(0, httpAttempts.get())
      NativeNetworkGuard.attempt(0)
      Log.i(TAG, "OPERATION_PASS mode=$mode http_attempts=0 native_sends=${nativeSends.get()} ask_boundaries=${askBoundaries.get()}")
    } finally {
      NativeLlmTestObserver.onCall = null; ModelPackHttpTestObserver.onRequest = null
      created.forEach { notes.purge(it) }
      packs.listAll().forEach { packs.delete(it.id) }; originalPacks.forEach { packs.upsert(it) }
      originalManifest?.let { ai.indexManifestRepository().upsert(it) }
      Log.i(TAG, "FIXTURE_CLEANUP_COMPLETE mode=$mode")
    }
  }
  companion object { const val TAG = "RealOfflineInference" }
}
