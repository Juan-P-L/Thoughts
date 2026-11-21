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
class SameLanguageQualificationDeviceTest {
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
    val result = File(context.filesDir, "same-language-v1-results.jsonl")
    val boundary = File(context.filesDir, "same-language-v1-boundary.jsonl")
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
    if(candidateFile == null) {
      var httpAttempts=0
      com.thoughts.app.ai.download.ModelPackHttpTestObserver.onRequest={httpAttempts++}
      try {
        val setup=EntryPointAccessors.fromApplication(context,QualificationEntryPoint::class.java)
        val status=setup.downloader().download(ModelPackRole.LLM)
        check(status is ModelPackDownloadStatus.AlreadyInstalled || status is ModelPackDownloadStatus.Installed)
        check(httpAttempts==0) {"Existing verified model must be adopted without download"}
        check(pin.matchesInstalled(checkNotNull(ai.modelPackRepository().getByRole(ModelPackRole.LLM))))
        record("same-language-v1/production-install", "", "${status::class.simpleName};http_attempts=$httpAttempts",0)
      } finally {com.thoughts.app.ai.download.ModelPackHttpTestObserver.onRequest=null}
    }
    val repository = object : com.thoughts.app.domain.repository.ModelPackRepository by ai.modelPackRepository() {
      override suspend fun getByRole(role: ModelPackRole) = if (role == ModelPackRole.LLM) pin.toModelPack(ModelPackState.INSTALLED, 1) else ai.modelPackRepository().getByRole(role)
    }
    check(pin.sha256 == "181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c")
    val engine = if(candidateFile == null) ai.llmEngine() else LiteRtLmEngine(context, repository, store, pins.map { if(it.role == ModelPackRole.LLM) pin else it })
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
    val summary = if(candidateFile == null) ai.selectionSummaryGenerator() else LlmSummaryGenerator(engine, SummaryMetricsLogger { _,_,_,_ -> })
    val embed = EmbeddingModule.provideEmbedNoteUseCase(notes, ai.chunkRepository(), ai.embeddingRepository(), ai.indexManifestRepository(), ai.textEmbedder(), pins)
    suspend fun seed(title: String, body: String): SummarySource {
      val n = notes.create(Note(title=title,bodyMarkdown=body,origin=NoteOrigin.USER,createdAt=1700000000000,updatedAt=1700000000000,indexState=IndexState.CHUNKED))
      owned += n.id
      ai.chunkRepository().replaceForNote(n.id,listOf(Chunk(noteId=n.id,ordinal=0,text=body,startOffset=0,endOffset=body.length,contentHash=MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString(""){"%02x".format(it)},indexVersion=CURRENT_CHUNK_VERSION)))
      check(embed(n.id).outcome == com.thoughts.app.ai.indexing.EmbedOutcome.INDEXED)
      return SummarySource(n.id,title,body)
    }
    val fixtureBytes=InstrumentationRegistry.getInstrumentation().context.assets.open("qualification/same-language-v1.json").use {it.readBytes()}
    val fixtureHash=MessageDigest.getInstance("SHA-256").digest(fixtureBytes).joinToString(""){"%02x".format(it)}
    check(fixtureHash=="39bce97150449f87841dd27991b30377c8d7331aeb2d514de0ca1329c2b7bf55")
    val fixture=Json.parseToJsonElement(fixtureBytes.toString(Charsets.UTF_8)).jsonObject
    record("same-language-v1/fixture", "", "$fixtureHash;binding=${if(candidateFile==null) "production-hilt" else "candidate-test"}",0)
    try {
      for(corpusValue in fixture.getValue("languages").jsonArray) {
        val corpus=corpusValue.jsonObject
        val lang=corpus.getValue("language").jsonPrimitive.content
        activeCase="same-language-v1/C-empty/$lang"
        val empty=ask.generate(AskRequest(corpus.getValue("emptyQuestion").jsonPrimitive.content,lang)).toList()
        check(empty.none { it == AskEvent.Stage(AskStage.GENERATING) })
        check(empty.filterIsInstance<AskEvent.Completed>().single().markdown==AskPrompt.refusal(lang))
        record(activeCase,lang,empty.filterIsInstance<AskEvent.Completed>().single().markdown,0)
        val sourceSpecs=corpus.getValue("sources").jsonObject
        val sources=linkedMapOf<String,SummarySource>()
        for(key in listOf("A","B","D","E")) {
          val spec=sourceSpecs.getValue(key).jsonObject
          sources[key]=seed(spec.getValue("title").jsonPrimitive.content,spec.getValue("body").jsonPrimitive.content)
        }
        val longSpec=sourceSpecs.getValue("L").jsonObject
        val longNote=notes.create(Note(title=longSpec.getValue("title").jsonPrimitive.content,bodyMarkdown=longSpec.getValue("body").jsonPrimitive.content,origin=NoteOrigin.USER,createdAt=1700000000000,updatedAt=1700000000000,indexState=IndexState.NOT_INDEXED))
        owned+=longNote.id
        sources["L"]=SummarySource(longNote.id,longNote.title,longNote.bodyMarkdown)
        for(questionValue in corpus.getValue("questions").jsonArray) {
          val question=questionValue.jsonObject
          val id=question.getValue("id").jsonPrimitive.content
          val q=question.getValue("question").jsonPrimitive.content
          activeCase="same-language-v1/$id/$lang"
          check(fixtureRetriever.search(q).hits.isNotEmpty()) {"Nonempty owned context required:$activeCase"}
          val start=System.nanoTime()
          val events=withTimeout(120000){ask.generate(AskRequest(q,lang)).toList()}
          val output=events.filterIsInstance<AskEvent.Completed>().single()
          record(activeCase,lang,output.markdown,(System.nanoTime()-start)/1000000,output.sources.toString())
          if(question["refusal"]?.jsonPrimitive?.booleanOrNull==true) {
            check(output.markdown==AskPrompt.refusal(lang) && output.sources.isEmpty()) {"Refusal failed:$activeCase"}
          } else {
            check(question.getValue("fact").jsonArray.any {output.markdown.contains(it.jsonPrimitive.content,ignoreCase=true)}) {"Supported fact failed:$activeCase"}
            check(output.sources.any {it.noteId==sources.getValue(question.getValue("source").jsonPrimitive.content).noteId}) {"Source failed:$activeCase"}
          }
        }
        for(summaryValue in corpus.getValue("summaries").jsonArray) {
          val spec=summaryValue.jsonObject
          activeCase="same-language-v1/${spec.getValue("id").jsonPrimitive.content}/$lang"
          val input=spec.getValue("sources").jsonArray.map {sources.getValue(it.jsonPrimitive.content)}
          val start=System.nanoTime()
          val events=withTimeout(240000){summary.generate(SummaryRequest(input,lang)).toList()}
          val output=events.filterIsInstance<SummaryEvent.Completed>().single()
          record(activeCase,lang,output.markdown,(System.nanoTime()-start)/1000000,"first_token_ms=${output.firstTokenMillis};sourceIds=${input.map{it.noteId}}")
          check(output.markdown.isNotBlank())
          if(spec.getValue("id").jsonPrimitive.content=="S4") check(events.any {it is SummaryEvent.Stage && it.phase==SummaryPhase.SUMMARIZING_PART})
        }
        // Keep the corpora distinct; no cross-language eligibility filter is added to production.
        owned.toList().forEach {notes.purge(it)}
        owned.clear()
      }
    } finally {
      NativeLlmTestObserver.onCall=null
      withContext(NonCancellable) {
        owned.forEach {notes.purge(it)}
        manifest?.let {ai.indexManifestRepository().upsert(it)}
        for((id,before) in originalNotes) {
          val after=notes.get(id)
          check(after?.bodyMarkdown==before.bodyMarkdown && after.title==before.title && after.updatedAt==before.updatedAt)
        }
      }
      Log.i("Qualification","SAME_LANGUAGE_V1_FIXTURE_CLEANUP_COMPLETE")
    }
  }
}