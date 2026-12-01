package com.thoughts.app.qualification

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.MainActivity
import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.inference.NativeLlmTestObserver
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.repository.AiRepository
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.feature.transform.*
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Opt-in production UI source opening and real native Stop/Retry seam. No device locale/radio changes. */
@RunWith(AndroidJUnit4::class)
class ProductionQualificationOperationalTest {
  @get:Rule val rule=createAndroidComposeRule<MainActivity>()
  @Test fun opensActualSourceAndRecoversAfterNativeCancellation(): Unit=runBlocking {
    assumeTrue(InstrumentationRegistry.getArguments().getString("thoughtsQualification")=="1")
    val context:Context=ApplicationProvider.getApplicationContext()
    val ai=EntryPointAccessors.fromApplication(context,AiEntryPoint::class.java)
    val pin=ai.pinnedModelPacks().first {it.role==ModelPackRole.LLM}
    check(pin.version=="gemma-4-e2b-it" && pin.matchesInstalled(checkNotNull(ai.modelPackRepository().getByRole(ModelPackRole.LLM))))
    val notes=notesRepository(); val owned=mutableListOf<Long>()
    val before=notes.listActive().associateBy {it.id}; val manifest=ai.indexManifestRepository().get()
    val result=File(context.filesDir,"operational-results.jsonl");result.writeText("")
    val boundary=File(context.filesDir,"operational-boundary.jsonl");boundary.writeText("")
    fun record(id:String,language:String,text:String) {result.appendText(buildJsonObject {put("id",id);put("language",language);put("output",text)}.toString()+"\n")}
    val fixture=Json.parseToJsonElement(InstrumentationRegistry.getInstrumentation().context.assets.open("qualification/same-language-v1.json").bufferedReader().use {it.readText()}).jsonObject
    val source=fixture.getValue("languages").jsonArray.associate {val c=it.jsonObject;c.getValue("language").jsonPrimitive.content to c.getValue("sources").jsonObject.getValue("A").jsonObject}
    val embed=EmbeddingModule.provideEmbedNoteUseCase(notes,ai.chunkRepository(),ai.embeddingRepository(),ai.indexManifestRepository(),ai.textEmbedder(),ai.pinnedModelPacks())
    val gate=EntryPointAccessors.fromApplication(context,QualificationEntryPoint::class.java).mutationGate()
    suspend fun seed(language:String):Note = gate.run {
      val spec=source.getValue(language)
      val body=spec.getValue("body").jsonPrimitive.content
      val n=notes.create(Note(title=spec.getValue("title").jsonPrimitive.content,bodyMarkdown=body,origin=NoteOrigin.USER,createdAt=1700000000000,updatedAt=1700000000000,indexState=IndexState.CHUNKED));owned+=n.id
      ai.chunkRepository().replaceForNote(n.id,listOf(Chunk(noteId=n.id,ordinal=0,text=body,startOffset=0,endOffset=body.length,contentHash=MessageDigest.getInstance("SHA-256").digest(body.toByteArray()).joinToString(""){"%02x".format(it)},indexVersion=CURRENT_CHUNK_VERSION)))
      val indexed=embed(n.id)
      check(indexed.outcome==com.thoughts.app.ai.indexing.EmbedOutcome.INDEXED) {"Owned fixture embedding failed:$indexed"}
      n
    }
    fun waitTag(tag:String)=rule.waitUntil(120000){rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()}
    try {
      val english=seed("en");val spanish=seed("es")
      waitTag("bottom_nav_ask_ai") // App-language DataStore startup gate resolves asynchronously.
      rule.onNodeWithTag("bottom_nav_ask_ai").performClick()
      rule.waitUntil(30000){rule.onAllNodes(hasTestTag("ask_input") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
      val language=EntryPointAccessors.fromApplication(context,com.thoughts.app.feature.settings.AppLanguageEntryPoint::class.java).appLanguageStore().language.first().code
      val target=if(language=="es") spanish else english
      rule.onNodeWithTag("ask_input").performTextReplacement(if(language=="es") "¿Cuándo es la revisión del lanzamiento?" else "When is the launch review?")
      rule.waitUntil(30000){rule.onAllNodes(hasTestTag("ask_send") and isEnabled()).fetchSemanticsNodes().isNotEmpty()}
      rule.onNodeWithTag("ask_send").performClick();Espresso.closeSoftKeyboard()
      waitTag("ask_sources")
      val answer=rule.onNodeWithTag("ask_answer").fetchSemanticsNode().config[SemanticsProperties.Text].joinToString(""){it.text}
      assertTrue(answer.contains(if(language=="es") "viernes" else "Friday",ignoreCase=true));record("actual-ui-answer",language,answer)
      rule.onNodeWithTag("ask_sources").performScrollTo().performClick()
      rule.onNodeWithTag("ask_source_${target.id}").performScrollTo().performClick()
      waitTag("note_editor_screen")
      rule.waitUntil(10000){runCatching {rule.onNodeWithTag("note_editor_body").assertTextContains(target.bodyMarkdown,substring=true)}.isSuccess}
      record("actual-source-open",language,"noteId=${target.id};body=${target.bodyMarkdown}")
      rule.runOnIdle {rule.activity.onBackPressedDispatcher.onBackPressed()}
      val closed=AtomicInteger()
      NativeLlmTestObserver.onCall={stage,config,prompt ->
        if(stage=="conversationClosed") closed.incrementAndGet()
        boundary.appendText(buildJsonObject {put("stage",stage);put("system",config.systemInstruction.toString());put("prompt",prompt);put("max_output",config.maxOutputToken)}.toString()+"\n")
      }
      val jobs=object:AiRepository by ai.aiRepository() {
        private var next=1000000L
        override suspend fun createJob(job:AiJob)=job.copy(id=next++)
        override suspend fun updateJob(job:AiJob)=job
        override suspend fun failIncompleteJobs(atMillis:Long,error:String)=0
      }
      for((initial,next) in listOf("en" to "es","es" to "en")) {
        val note=if(initial=="en") english else spanish
        val requests=CopyOnWriteArrayList<SummaryRequest>();var hold=true
        val held=CompletableDeferred<Unit>()
        val generator=object : SelectionSummaryGenerator { override fun generate(request:SummaryRequest):Flow<SummaryEvent> = flow {
          requests+=request;val holdThis=hold
          ai.selectionSummaryGenerator().generate(request).collect {event ->
            emit(event)
            if(holdThis && event is SummaryEvent.Delta){held.complete(Unit);awaitCancellation()}
          }
        }}
        lateinit var vm:TransformPromptViewModel
        rule.runOnIdle {vm=TransformPromptViewModel(listOf(note.id),"summarize","Qualification",initial,pin.version,notes,jobs,ai.generatedNoteRepository(),generator)}
        withTimeout(120000){held.await()}
        val captured=requests.single()
        assertEquals(initial,captured.language);assertEquals(note.bodyMarkdown,captured.sources.single().bodyMarkdown)
        val changed=source.getValue(next)
        notes.update(note.copy(title=changed.getValue("title").jsonPrimitive.content,bodyMarkdown=changed.getValue("body").jsonPrimitive.content,updatedAt=note.updatedAt+1,indexState=IndexState.STALE))
        assertEquals(note.bodyMarkdown,captured.sources.single().bodyMarkdown)
        val closeBefore=closed.get()
        rule.runOnIdle {vm.stop()}
        rule.waitUntil(30000){closed.get()>closeBefore}
        assertEquals(TransformPromptPhase.CANCELLED,vm.uiState.value.phase)
        record("native-cancel-$initial",initial,"cancelled;conversationClosed;originalSourceRetained")
        hold=false
        rule.runOnIdle {vm.retry(next)}
        rule.waitUntil(120000){vm.uiState.value.phase in setOf(TransformPromptPhase.COMPLETED,TransformPromptPhase.FAILED)}
        assertEquals(TransformPromptPhase.COMPLETED,vm.uiState.value.phase)
        assertEquals(listOf(initial,next),requests.map {it.language})
        assertEquals(changed.getValue("body").jsonPrimitive.content,requests.last().sources.single().bodyMarkdown)
        val draft=vm.uiState.value.draftMarkdown
        assertTrue(draft.contains(if(next=="es") "viernes" else "Friday",ignoreCase=true))
        record("retry-recovery-$initial-$next",next,draft)
        rule.runOnIdle {vm.retry(initial)} // A completed draft is retained, never translated by a new locale value.
        assertEquals(2,requests.size);assertEquals(draft,vm.uiState.value.draftMarkdown)
        record("completed-draft-retained-$next",next,draft)
      }
    } finally {
      NativeLlmTestObserver.onCall=null
      withContext(NonCancellable){owned.forEach {notes.purge(it)};manifest?.let{ai.indexManifestRepository().upsert(it)}
        for((id,n) in before){val after=notes.get(id);check(after?.bodyMarkdown==n.bodyMarkdown && after.title==n.title && after.updatedAt==n.updatedAt)}}
    }
  }
}