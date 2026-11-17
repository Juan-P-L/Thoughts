package com.thoughts.app.ai

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.prompting.AskPrompt
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.model.matchesInstalled
import kotlinx.coroutines.flow.first
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real production retrieval + generation over the agreed synthetic bilingual fixture. No download. */
@RunWith(AndroidJUnit4::class)
class RealGroundedAnswerDeviceTest {
  private val context: Context = ApplicationProvider.getApplicationContext()
  private val ai = EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)
  private var optedIn = false
  private var fixtureStarted = false
  private var preserveSetup = false
  private var originalManifest: com.thoughts.app.domain.model.IndexManifest? = null
  private var originalPacks = emptyList<com.thoughts.app.domain.model.ModelPack>()
  private var originalAcceptance = false
  @Volatile private var boundaryCase = ""
  private val nativeCalls = java.util.concurrent.CopyOnWriteArrayList<String>()
  @Before fun requireOptIn() {
    optedIn = InstrumentationRegistry.getArguments().getString("thoughtsRealGroundedAnswer") == "1"
    assumeTrue("Set thoughtsRealGroundedAnswer=1", optedIn)
    for (pack in ai.pinnedModelPacks()) {
      val file = File(FileModelPackFileStore.forContext(context).finalPath(pack.fileName))
      assertTrue("Provision pinned ${pack.version} before real gate", file.isFile && file.length() == pack.sizeBytes)
    }
    preserveSetup = InstrumentationRegistry.getArguments().getString("thoughtsPreserveSetup") == "1"
    if (preserveSetup) runBlocking {
      originalManifest = ai.indexManifestRepository().get()
      originalPacks = ai.modelPackRepository().listAll()
      originalAcceptance = ai.licenseAcceptanceStore().isAccepted.first()
      for (pin in ai.pinnedModelPacks()) assertTrue("Downloaded pack metadata must match pin", pin.matchesInstalled(originalPacks.first { it.role == pin.role }))
    }
    File(context.cacheDir, "grounded-synthetic-review.txt").writeText("")
    File(context.cacheDir, "grounded-synthetic-requests.txt").writeText("")
    File(context.cacheDir, "grounded-native-boundary.jsonl").writeText("")
    fixtureStarted = true
    if (preserveSetup) clearOnlyNotes() else { clearLibrary(); clearAiSetup(); seedInstalledModelPacks() }
    nativeCalls.clear()
    com.thoughts.app.ai.inference.NativeLlmTestObserver.onCall = { stage, config, prompt ->
      nativeCalls += stage
      val record = kotlinx.serialization.json.buildJsonObject {
        put("case", kotlinx.serialization.json.JsonPrimitive(boundaryCase))
        put("stage", kotlinx.serialization.json.JsonPrimitive(stage))
        put("thread", kotlinx.serialization.json.JsonPrimitive(Thread.currentThread().name))
        put("system", kotlinx.serialization.json.JsonPrimitive(config.systemInstruction?.contents?.filterIsInstance<com.google.ai.edge.litertlm.Content.Text>()?.joinToString("") { it.text }))
        put("prompt", kotlinx.serialization.json.JsonPrimitive(prompt))
        put("initial_messages", kotlinx.serialization.json.JsonPrimitive(config.initialMessages.size))
        put("tools", kotlinx.serialization.json.JsonPrimitive(config.tools.size))
        put("max_output", kotlinx.serialization.json.JsonPrimitive(config.maxOutputToken))
        put("sampler", kotlinx.serialization.json.JsonPrimitive(config.samplerConfig.toString()))
        put("chat_template", kotlinx.serialization.json.JsonPrimitive(config.chatTemplate))
      }
      File(context.cacheDir, "grounded-native-boundary.jsonl").appendText(record.toString() + "\n")
    }
  }
  @After fun cleanUp() {
    com.thoughts.app.ai.inference.NativeLlmTestObserver.onCall = null
    if (fixtureStarted) {
      if (preserveSetup) {
        clearOnlyNotes()
        runBlocking {
          originalManifest?.let { ai.indexManifestRepository().upsert(it) }
          assertEquals("Model metadata preserved", originalPacks, ai.modelPackRepository().listAll())
          assertEquals("License acceptance preserved", originalAcceptance, ai.licenseAcceptanceStore().isAccepted.first())
        }
      } else { clearLibrary(); clearAiSetup() }
    }
  }
  private fun clearOnlyNotes() = runBlocking {
    val notes = notesRepository()
    notes.purgeDeletedBefore(Long.MAX_VALUE)
    notes.listActive().forEach { notes.purge(it.id) }
  }

  @Test fun bilingualSupportedAndNonansweringQuestionsUseRealModels() = runBlocking {
    val generator = ai.askAnswerGenerator()
    val failures = mutableListOf<String>()
    // Empty library is deterministic even with installed models: no generation stage is entered.
    for (language in listOf("en", "es")) {
      val events = generator.generate(AskRequest("Unanswerable?", language)).toList()
      assertTrue(events.none { it == AskEvent.Stage(AskStage.GENERATING) })
      assertEquals(AskPrompt.refusal(language), events.filterIsInstance<AskEvent.Completed>().single().markdown)
    }
    val embed = EmbeddingModule.provideEmbedNoteUseCase(notesRepository(), ai.chunkRepository(),
      ai.embeddingRepository(), ai.indexManifestRepository(), ai.textEmbedder(), ai.pinnedModelPacks())
    val seeded = seedRetrievalFixture(notesRepository(), ai.chunkRepository(), embed)
    for (case in retrievalFixtureQuestions) {
      val expected = seeded.first { it.title == case.expectedTitle }
      val start = System.nanoTime()
      boundaryCase = "supported/${case.language}"
      captureRequest("supported", AskRequest(case.question, case.language))
      val events = generator.generate(AskRequest(case.question, case.language)).toList()
      val completed = events.filterIsInstance<AskEvent.Completed>().singleOrNull()
      val fact = completed?.markdown?.contains(case.expectedFact, ignoreCase = true) == true
      val source = completed?.sources?.any { it.noteId == expected.noteId && expected.chunkId in it.chunkIds } == true
      review("supported", case.language, completed?.markdown)
      log("supported", case.language, start, fact && source, completed?.markdown?.length ?: 0)
      if (!fact || !source) failures += "${case.language}: supported answer lacks expected fact/source"
    }
    for ((language, question) in listOf("en" to "How many attendees will attend the launch review?",
      "es" to "¿Cuántos asistentes tendrá la revisión del lanzamiento?")) {
      if (ai.hybridRetriever().search(question).hits.isEmpty()) failures += "$language: related refusal context was empty"
      val start = System.nanoTime()
      boundaryCase = "no_answer/$language"
      captureRequest("no_answer", AskRequest(question, language))
      val completed = generator.generate(AskRequest(question, language)).toList().filterIsInstance<AskEvent.Completed>().singleOrNull()
      val refused = completed?.markdown == AskPrompt.refusal(language) && completed.sources.isEmpty()
      review("no_answer", language, completed?.markdown)
      log("no_answer", language, start, refused, completed?.markdown?.length ?: 0)
      if (!refused) failures += "$language: related notes lack attendee count; exact localized refusal required"
    }
    assertEquals("Actual native create count", 4, nativeCalls.count { it == "createConversation" })
    assertEquals("Actual native send count", 4, nativeCalls.count { it == "sendMessageAsync" })
    assertTrue(failures.joinToString("; "), failures.isEmpty())
  }
  // Reconstruct the request through the exact production adapter against unchanged fixture rows
  // immediately before the real DI-bound generation. Only the recording engine is fake; this
  // evidence phase is not included in, and cannot satisfy, any real output assertion above.
  private suspend fun captureRequest(kind: String, input: AskRequest) {
    val file = File(context.cacheDir, "grounded-synthetic-requests.txt")
    file.appendText("$kind/${input.language}\n")
    val recording = object : com.thoughts.app.domain.inference.LlmEngine {
      override fun generate(request: com.thoughts.app.domain.inference.LanguageModelRequest): kotlinx.coroutines.flow.Flow<String> {
        file.appendText("output_tokens=${request.maxOutputTokens} temperature=${request.temperature}\nSYSTEM\n${request.systemInstruction}\nPROMPT\n${request.prompt}\n\n")
        return kotlinx.coroutines.flow.flowOf("Synthetic request capture only")
      }
    }
    com.thoughts.app.ai.answering.LlmAskAnswerGenerator(ai.hybridRetriever(), notesRepository(), ai.chunkRepository(), recording)
      .generate(input).toList()
  }
  // Test-only synthetic answers, private cache, removed by the host after human/agent fidelity review.
  // They are never printed to logcat or included in telemetry; no user-library text is captured.
  private fun review(kind: String, language: String, output: String?) {
    File(context.cacheDir, "grounded-synthetic-review.txt").appendText("$kind/$language\n${output ?: "<no completion>"}\n\n")
  }
  private fun log(kind: String, language: String, start: Long, passed: Boolean, chars: Int) {
    val line = "kind=$kind language=$language passed=$passed chars=$chars elapsed_ms=${(System.nanoTime()-start)/1_000_000} " +
      "models=${ai.pinnedModelPacks().joinToString { it.version }} prompt=${AskPrompt.VERSION}"
    Log.i("RealGroundedAnswer", line); println("RealGroundedAnswer $line")
  }
}
