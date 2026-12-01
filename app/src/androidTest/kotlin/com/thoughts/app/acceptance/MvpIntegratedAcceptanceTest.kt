package com.thoughts.app.acceptance

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.MainActivity
import com.thoughts.app.data.objectbox.entity.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.ai.*
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.feature.notes.NotesEntryPoint
import com.thoughts.app.feature.settings.AppLanguageEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.*
import java.io.*
import java.util.zip.*
import org.junit.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue

/** Opt-in physical acceptance. Never clears a library or model/setup preferences. */
class MvpIntegratedAcceptanceTest {
 @get:Rule val rule=createAndroidComposeRule<MainActivity>()
 @Test fun ownedIntegratedLoop():Unit=runBlocking {
  assumeTrue(InstrumentationRegistry.getArguments().getString("thoughtsMvpAcceptance")=="1")
  val c=ApplicationProvider.getApplicationContext<Context>()
  val ports=EntryPointAccessors.fromApplication(c,NotesEntryPoint::class.java)
  val ai=EntryPointAccessors.fromApplication(c,AiEntryPoint::class.java)
  val store=EntryPointAccessors.fromApplication(c,AcceptanceEntryPoint::class.java).boxStore()
  val language=EntryPointAccessors.fromApplication(c,AppLanguageEntryPoint::class.java).appLanguageStore()
  val originalLanguage=language.language.first()
  val notes=ports.noteRepository()
  val original=notes.listActive().associateBy{it.id}
  val originalTags=ports.tagRepository().listAll()
  val manifest=ai.indexManifestRepository().get()
  val owned=mutableListOf<Long>();val jobs=mutableListOf<Long>();val results=mutableListOf<Long>()
  var tagId=0L
  val out=File(c.filesDir,"mvp-integrated-results.jsonl");out.writeText("")
  fun record(id:String,text:String){out.appendText(buildJsonObject{put("id",id);put("output",text)}.toString()+"\n")}
  fun waitTag(tag:String)=rule.waitUntil(30000){rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()}
  suspend fun indexed(id:Long){withTimeout(90000){while(notes.get(id)?.indexState!=IndexState.INDEXED)delay(100)}}
  val title="MVP final owned capture ${System.currentTimeMillis()}"
  val body="The launch review is Friday. Mira approved the blue prototype and requested two demos."
  try {
   waitTag("notes_new_note");rule.onNodeWithTag("notes_new_note").performClick();waitTag("note_editor_body")
   rule.onNodeWithTag("note_editor_title").performTextReplacement(title)
   rule.onNodeWithTag("note_editor_body").performTextReplacement(body)
   val note=withTimeout(30000){var found:Note?=null;while(found==null){found=notes.listActive().firstOrNull{it.title==title && it.bodyMarkdown==body};if(found==null)delay(100)};found}
   owned+=note.id
   val tag=ports.tagRepository().getOrCreate("MVP-owned-${note.id}",System.currentTimeMillis());tagId=tag.id
   ports.noteTagRepository().add(note.id,tag.id,System.currentTimeMillis())
   indexed(note.id);assertTrue(ai.chunkRepository().getForNote(note.id).isNotEmpty())
   assertTrue(ai.chunkRepository().getForNote(note.id).all { ai.embeddingRepository().getByChunkAndModel(it.id, com.thoughts.app.domain.embedding.EMBEDDING_MODEL_ID) != null })
   record("capture-tag-autoindex","editor autosave;note=${note.id};indexed;tag=${tag.id}")
   rule.runOnIdle{rule.activity.onBackPressedDispatcher.onBackPressed()};waitTag("notes_search_field")
   rule.onNodeWithTag("notes_search_field").performTextReplacement(title)
   rule.waitUntil(10000){rule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()};record("actual-ui-search",title)
   rule.onNodeWithTag("notes_search_clear").performClick()
   val summary=withTimeout(120000){ai.selectionSummaryGenerator().generate(SummaryRequest(listOf(SummarySource(note.id,title,body)),"en")).filterIsInstance<SummaryEvent.Completed>().first()}
   assertTrue(summary.markdown.contains("Friday",true));assertTrue(summary.markdown.contains("Mira"))
   val job=ai.aiRepository().createJob(AiJob(action=AiAction.SUMMARIZE,scope=AiScope.SELECTION,sourceNoteIds=listOf(note.id),llmModelVersion=ai.pinnedModelPacks().first{it.role==ModelPackRole.LLM}.version,promptTemplateVersion=SUMMARY_PROMPT_TEMPLATE_VERSION,createdAt=System.currentTimeMillis(),state=AiJobState.COMPLETED));jobs+=job.id
   val edited=summary.markdown+"\n\nReviewed final acceptance summary."
   val saved=ai.generatedNoteRepository().save(GeneratedNoteDraft(job.id,"MVP reviewed summary",edited,listOf(AiSourceDraft(note.id,title,body)),System.currentTimeMillis()))
   owned+=saved.id;results+=checkNotNull(saved.aiResultId)
   assertEquals(NoteOrigin.AI,saved.origin);assertEquals(edited,notes.get(saved.id)!!.bodyMarkdown)
   val result=ai.aiRepository().getResult(saved.aiResultId!!)!!;assertEquals(saved.id,result.savedNoteId)
   assertEquals(note.id,ai.aiRepository().sourcesForResult(result.id).single().noteId)
   indexed(saved.id);record("generated-save",edited)
   // Export through production, filter archive in memory to owned rows, then import production.
   val all=ByteArrayOutputStream();ports.backupRepository().exportTo(all)
   val payload=ZipInputStream(ByteArrayInputStream(all.toByteArray())).use{it.nextEntry;Json.parseToJsonElement(it.readBytes().toString(Charsets.UTF_8)).jsonObject}
   fun filtered(key:String,ids:Collection<Long>,field:String="id")=JsonArray(payload.getValue(key).jsonArray.filter{it.jsonObject.getValue(field).jsonPrimitive.long in ids})
   val archive=JsonObject(payload.toMutableMap().apply{
    put("notes",filtered("notes",owned));put("tags",filtered("tags",listOf(tag.id)));put("noteTags",filtered("noteTags",owned,"noteId"));put("aiJobs",filtered("aiJobs",jobs));put("aiResults",filtered("aiResults",results));put("aiSources",filtered("aiSources",results,"resultId"))
   })
   val zip=ByteArrayOutputStream();ZipOutputStream(zip).use{it.putNextEntry(ZipEntry("backup.json"));it.write(archive.toString().toByteArray());it.closeEntry()}
   val expected=owned.associateWith{notes.get(it)!!}
   notes.update(notes.get(note.id)!!.copy(bodyMarkdown="Temporary owned edit",updatedAt=System.currentTimeMillis(),indexState=IndexState.STALE))
   ports.backupRepository().importFrom(ByteArrayInputStream(zip.toByteArray()))
   for((id,before) in expected){val after=notes.get(id)!!;assertEquals(before.title,after.title);assertEquals(before.bodyMarkdown,after.bodyMarkdown);assertEquals(before.createdAt,after.createdAt);assertEquals(before.updatedAt,after.updatedAt);assertEquals(before.origin,after.origin);assertEquals(before.aiResultId,after.aiResultId);indexed(id)}
   assertEquals(tag.id,ports.noteTagRepository().tagsForNote(note.id).single().id)
   assertEquals(note.id,ai.aiRepository().sourcesForResult(result.id).single().noteId)
   record("owned-backup-roundtrip","production export/in-memory owned filter/production import;notes/tags/times/origin/provenance retained;automatic reindex complete")
   rule.onNodeWithTag("notes_search_field").performTextReplacement("MVP reviewed summary")
   rule.waitUntil(10000){rule.onAllNodesWithText("MVP reviewed summary").fetchSemanticsNodes().isNotEmpty()}
   record("saved-note-visible","Generated Note visible through Notes search")
  } finally {
   withContext(NonCancellable){
    // If editor capture failed before ID lookup, reclaim only this exact unique owned title.
    notes.listActive().filter{it.title==title && it.id !in original}.forEach{if(it.id !in owned)owned+=it.id}
    owned.forEach{notes.purge(it)}
    if(tagId!=0L)ports.tagRepository().delete(tagId)
    store.runInTx {val sb=store.boxFor(AiSourceEntity::class.java);sb.all.filter{it.resultId in results}.forEach{sb.remove(it.id)};results.forEach{store.boxFor(AiResultEntity::class.java).remove(it)};jobs.forEach{store.boxFor(AiJobEntity::class.java).remove(it)}}
    manifest?.let{ai.indexManifestRepository().upsert(it)}
    if(language.language.first()!=originalLanguage)language.set(originalLanguage)
    for((id,before)in original){val after=notes.get(id)!!;check(after.title==before.title&&after.bodyMarkdown==before.bodyMarkdown&&after.updatedAt==before.updatedAt&&after.createdAt==before.createdAt&&after.aiResultId==before.aiResultId)}
    check(ports.tagRepository().listAll()==originalTags)
    check(owned.none{notes.get(it)!=null})
    record("preservation-cleanup","originalNotes=${original.size};originalTags=${originalTags.size};owned notes/tag/job/result/source purged;original language restored")
   }
  }
 }
}
