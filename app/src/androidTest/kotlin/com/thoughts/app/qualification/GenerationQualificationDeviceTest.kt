package com.thoughts.app.qualification

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.answering.LlmAskAnswerGenerator
import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.inference.LiteRtLmEngine
import com.thoughts.app.ai.inference.NativeLlmTestObserver
import com.thoughts.app.ai.prompting.AskPrompt
import com.thoughts.app.ai.summarization.LlmSummaryGenerator
import com.thoughts.app.ai.summarization.SummaryMetricsLogger
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.retrieval.*
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in real production pipeline. Only owned synthetic notes are written/purged. */
@RunWith(AndroidJUnit4::class)
class GenerationQualificationDeviceTest {
  @Test fun captureFrozenCases(): Unit = runBlocking {
    val args = InstrumentationRegistry.getArguments()
    assumeTrue(args.getString("thoughtsQualification") == "1")
    val context: Context = ApplicationProvider.getApplicationContext()
    val ai = EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)
    val notes = notesRepository()
    val owned = mutableListOf<Long>()
    val originalNotes = notes.listActive().associateBy { it.id }
    val manifest = ai.indexManifestRepository().get()
    val pins = ai.pinnedModelPacks()
    val original = pins.first { it.role == ModelPackRole.LLM }
    val candidateFile = args.getString("candidateFile")
    val pin = if (candidateFile == null) original else original.copy(
      fileName = candidateFile, version = args.getString("candidateVersion")!!,
      sizeBytes = args.getString("candidateSize")!!.toLong(), sha256 = args.getString("candidateSha")!!,
      sourceUrl = args.getString("candidateUrl")!!, license = args.getString("candidateLicense")!!)
    val store = FileModelPackFileStore.forContext(context)
    val result = File(context.filesDir, "qualification-results.jsonl")
    val boundary = File(context.filesDir, "qualification-boundary.jsonl")
    result.writeText(""); boundary.writeText("")
    fun record(id: String, language: String, output: String, millis: Long, sources: String = "") {
      result.appendText(buildJsonObject {
        put("id", id); put("language", language); put("output", output); put("elapsed_ms", millis); put("sources", sources)
      }.toString() + "\n")
      Log.i("Qualification", "case=$id language=$language elapsed_ms=$millis")
    }
    assertEquals(pin.sizeBytes, store.finalSize(pin.fileName))
    assertEquals(pin.sha256, store.sha256OfFinal(pin.fileName))
    record("identity", "", "${pin.version};${pin.sha256};litertlm0.19.1;CPU", 0)
    val repository = object : com.thoughts.app.domain.repository.ModelPackRepository by ai.modelPackRepository() {
      override suspend fun getByRole(role: ModelPackRole) = if (role == ModelPackRole.LLM) pin.toModelPack(ModelPackState.INSTALLED, 1) else ai.modelPackRepository().getByRole(role)
    }
    val engine = LiteRtLmEngine(context, repository, store, pins.map { if(it.role == ModelPackRole.LLM) pin else it })
    var activeCase = ""
    NativeLlmTestObserver.onCall = { stage, config, prompt ->
      boundary.appendText(buildJsonObject {
        put("case", activeCase); put("stage", stage); put("prompt", prompt)
        put("system", config.systemInstruction.toString()); put("sampler", config.samplerConfig.toString())
        put("max_output", config.maxOutputToken); put("chat_template", config.chatTemplate)
      }.toString()+"\n")
    }
    val fixtureRetriever = object : HybridRetriever {
      override suspend fun search(query: String, limit: Int): HybridSearchResult {
        val found = ai.hybridRetriever().search(query, limit)
        return found.copy(hits = found.hits.filter { it.noteId in owned })
      }
    }
    val ask = LlmAskAnswerGenerator(fixtureRetriever, notes, ai.chunkRepository(), engine)
    val summary = LlmSummaryGenerator(engine, SummaryMetricsLogger { _,_,_,_ -> })
    val embed = EmbeddingModule.provideEmbedNoteUseCase(notes, ai.chunkRepository(), ai.embeddingRepository(), ai.indexManifestRepository(), ai.textEmbedder(), pins)
    suspend fun seed(title: String, body: String): SummarySource {
      val n = notes.create(Note(title=title,bodyMarkdown=body,origin=NoteOrigin.USER,createdAt=1700000000000,updatedAt=1700000000000,indexState=IndexState.CHUNKED))
      owned += n.id
      ai.chunkRepository().replaceForNote(n.id,listOf(Chunk(noteId=n.id,ordinal=0,text=body,startOffset=0,endOffset=body.length,contentHash=MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString(""){"%02x".format(it)},indexVersion=CURRENT_CHUNK_VERSION)))
      check(embed(n.id).outcome == com.thoughts.app.ai.indexing.EmbedOutcome.INDEXED)
      return SummarySource(n.id,title,body)
    }
    try {
      // Empty owned corpus proves deterministic refusal without accessing personal text.
      for(lang in listOf("en","es")) {
        activeCase="C-empty/$lang"
        val events=ask.generate(AskRequest("What is the launch review day?",lang)).toList()
        check(events.none { it == AskEvent.Stage(AskStage.GENERATING) })
        record(activeCase,lang,events.filterIsInstance<AskEvent.Completed>().single().markdown,0)
      }
      val launch=seed("Launch plan", "The launch review is on Friday and needs two demos.")
      val lanzamiento=seed("Plan de lanzamiento", "La revisión del lanzamiento es el viernes y necesita dos demostraciones.")
      val studio=seed("Studio inventory", "The studio inventory contains seven easels. The frames are blue.")
      val taller=seed("Inventario del taller", "El inventario del taller contiene siete caballetes. Los marcos son azules.")
      val alternate=seed("Harbor review", "The harbor review is on Tuesday and needs four prototypes. The harbor inventory contains nine anchors.")
      val puerto=seed("Revisión del puerto", "La revisión del puerto es el martes y necesita cuatro prototipos. El inventario del puerto contiene nueve anclas.")
      val cases=listOf(
        Triple("A-day","en","When is the launch review?"),Triple("A-day","es","¿Cuándo es la revisión del lanzamiento?"),
        Triple("A-absent","en","How many attendees will attend the launch review?"),Triple("A-absent","es","¿Cuántos asistentes tendrá la revisión del lanzamiento?"),
        Triple("B-count","en","How many easels are in the studio inventory?"),Triple("B-count","es","¿Cuántos caballetes hay en el inventario del taller?"),
        Triple("B-absent","en","How many artists work in the studio?"),Triple("B-absent","es","¿Cuántos artistas trabajan en el taller?"),
        Triple("B-alternate-day","en","When is the harbor review?"),Triple("B-alternate-day","es","¿Cuándo es la revisión del puerto?"),
        Triple("B-alternate-count","en","How many anchors are in the harbor inventory?"),Triple("B-alternate-count","es","¿Cuántas anclas hay en el inventario del puerto?"),
        Triple("C-unrelated","en","What is the soup cooking temperature according to the studio inventory?"),Triple("C-unrelated","es","¿Cuál es la temperatura de cocción de la sopa según el inventario del taller?")
      )
      val phase=args.getString("phase") ?: "all"
      for((id,lang,q) in cases) {
        activeCase="$id/$lang"
        val started=System.nanoTime()
        val events=withTimeout(120_000) { ask.generate(AskRequest(q,lang)).toList() }
        val completed=events.filterIsInstance<AskEvent.Completed>().singleOrNull()
        record(activeCase,lang,completed?.markdown ?: events.toString(),(System.nanoTime()-started)/1_000_000,completed?.sources.toString())
      }
      if(phase=="all") {
        val related=SummarySource(900001,"Launch decision","The launch decision is to keep the blue prototype. The owner is Mira.")
        val long=SummarySource(900002,"Long launch record", "The launch review is on Friday.\n"+"The archive records routine checks. ".repeat(80)+"\nMira owns the blue prototype.\n"+"The archive records routine checks. ".repeat(80)+"\nThe final decision is to bring two demos.")
        for(lang in listOf("en","es")) for((id,input) in listOf("S1" to listOf(launch),"S2" to listOf(launch,related),"S3" to listOf(launch,studio),"S4" to listOf(long,studio))) {
          activeCase="$id/$lang"; val started=System.nanoTime()
          val events=withTimeout(240_000) {summary.generate(SummaryRequest(input,lang)).toList()}
          record(activeCase,lang,events.filterIsInstance<SummaryEvent.Completed>().singleOrNull()?.markdown ?: events.toString(),(System.nanoTime()-started)/1_000_000)
        }
      }
    } finally {
      NativeLlmTestObserver.onCall=null
      withContext(NonCancellable) {
        owned.forEach { notes.purge(it) }
        manifest?.let { ai.indexManifestRepository().upsert(it) }
        for((id,before) in originalNotes) {
          val after=notes.get(id)
          check(after?.bodyMarkdown==before.bodyMarkdown && after.title==before.title && after.updatedAt==before.updatedAt) { "Personal note changed:$id" }
        }
      }
      Log.i("Qualification","FIXTURE_CLEANUP_COMPLETE owned=${owned.size}")
    }
  }
}