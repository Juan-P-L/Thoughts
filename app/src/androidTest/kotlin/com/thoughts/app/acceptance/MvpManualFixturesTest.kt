package com.thoughts.app.acceptance

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.domain.model.*
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.feature.notes.NotesEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.*
import org.junit.Test
import org.junit.Assert.*
import org.junit.Assume.assumeTrue

/** Owns only the final human-review fixtures, across separate invocations. */
class MvpManualFixturesTest {
 @Test fun fixtures():Unit=runBlocking {
  val phase=InstrumentationRegistry.getArguments().getString("mvpManualPhase")
  assumeTrue(phase=="seed"||phase=="cleanup")
  val c=ApplicationProvider.getApplicationContext<Context>()
  val p=c.getSharedPreferences("mvp-manual-fixtures",Context.MODE_PRIVATE)
  val n=EntryPointAccessors.fromApplication(c,NotesEntryPoint::class.java)
  val ai=EntryPointAccessors.fromApplication(c,AiEntryPoint::class.java)
  if(phase=="seed") {
   check(!p.contains("ids")){"Manual fixtures already exist; clean explicitly"}
   val asset=InstrumentationRegistry.getInstrumentation().context.assets.open("qualification/same-language-v1.json").bufferedReader().use{Json.parseToJsonElement(it.readText()).jsonObject}
   val language=EntryPointAccessors.fromApplication(c,com.thoughts.app.feature.settings.AppLanguageEntryPoint::class.java).appLanguageStore()
   check(p.edit().putString("language",language.language.first().code).commit())
   val fileStore=com.thoughts.app.ai.download.FileModelPackFileStore.forContext(c)
   for(pin in ai.pinnedModelPacks()){assertEquals(pin.sizeBytes,fileStore.finalSize(pin.fileName));assertEquals(pin.sha256,fileStore.sha256OfFinal(pin.fileName));println("MVP_MODEL_VERIFIED ${pin.version};${pin.sizeBytes};${pin.sha256}")}
   val ids=mutableListOf<Long>()
   for(corpus in asset.getValue("languages").jsonArray) {
    val language=corpus.jsonObject.getValue("language").jsonPrimitive.content
    val sources=corpus.jsonObject.getValue("sources").jsonObject
    for(key in listOf("A","B")) {
     val s=sources.getValue(key).jsonObject
     val note=n.noteRepository().create(Note(title="[MVP $language] "+s.getValue("title").jsonPrimitive.content,bodyMarkdown=s.getValue("body").jsonPrimitive.content,origin=NoteOrigin.USER,createdAt=System.currentTimeMillis(),updatedAt=System.currentTimeMillis(),indexState=IndexState.STALE))
     ids+=note.id
     check(p.edit().putString("ids",ids.joinToString(",")).commit())
     n.reindexScheduler().schedule(note.id)
    }
   }
   withTimeout(90000){while(ids.any{n.noteRepository().get(it)?.indexState!=IndexState.INDEXED})delay(100)}
   println("MVP_MANUAL_READY ids=${ids.joinToString(",")};4same-language source notes indexed;facts Friday/Mira/blueprototype/twodemos and7easels")
  } else {
   val ids=p.getString("ids","")!!.split(",").mapNotNull{it.toLongOrNull()}
   val store=EntryPointAccessors.fromApplication(c,AcceptanceEntryPoint::class.java).boxStore()
   val sources=store.boxFor(com.thoughts.app.data.objectbox.entity.AiSourceEntity::class.java)
   val results=store.boxFor(com.thoughts.app.data.objectbox.entity.AiResultEntity::class.java)
   val jobs=store.boxFor(com.thoughts.app.data.objectbox.entity.AiJobEntity::class.java)
   val firstOwnedTime=ids.mapNotNull{n.noteRepository().get(it)?.createdAt}.minOrNull() ?: Long.MAX_VALUE
   val ownedJobs=jobs.all.filter{it.createdAt>=firstOwnedTime&&it.sourceNoteIds.isNotEmpty()&&it.sourceNoteIds.all{sourceId->sourceId in ids}}.map{it.id}
   val ownedResults=results.all.filter{it.jobId in ownedJobs}
   ownedResults.mapNotNull{it.savedNoteId}.filter{it!=0L}.forEach{n.noteRepository().purge(it)}
   ids.forEach{n.noteRepository().purge(it)}
   store.runInTx {sources.all.filter{it.resultId in ownedResults.map{r->r.id}}.forEach{sources.remove(it.id)};ownedResults.forEach{results.remove(it.id)};ownedJobs.forEach{jobs.remove(it)}}
   val language=EntryPointAccessors.fromApplication(c,com.thoughts.app.feature.settings.AppLanguageEntryPoint::class.java).appLanguageStore()
   p.getString("language",null)?.let{language.set(com.thoughts.app.domain.settings.AppLanguage.fromCode(it))}
   check(p.edit().clear().commit());assertTrue(ids.none{n.noteRepository().get(it)!=null})
   println("MVP_MANUAL_FIXTURES_CLEANED")
  }
 }
}