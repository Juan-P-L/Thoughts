package com.thoughts.app.ai.indexing

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.domain.embedding.*
import com.thoughts.app.domain.index.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.repository.*
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class IndexRecoveryPersistenceTest : ObjectBoxTestBase() {
  private val stages = IndexStageRunner()
  private val noFull = object : LibraryReindexer {
    override val state = kotlinx.coroutines.flow.MutableStateFlow(LibraryReindexState())
    override fun start() = false
    override fun cancel() = Unit
  }
  private fun pass(scope: CoroutineScope, available: Boolean = true,
    checkpoint: ReindexCheckpoint = NoReindexCheckpoint, full: LibraryReindexer = noFull,
    runNotes: NoteRepository = noteRepository(),
    afterEmbed: suspend (Long) -> Unit = {},
  ): IndexRecoveryPass {
    val chunk = IndexNoteUseCase(runNotes, chunkRepository(), indexManifestRepository(), NoteChunker())
    val embed = EmbedNoteUseCase(runNotes, chunkRepository(), embeddingRepository(), indexManifestRepository(),
      object : TextEmbedder { override suspend fun embed(input: EmbeddingInput) = FloatArray(768) { if (it == 0) 1f else 0f } }, "pin")
    return IndexRecoveryPass(runNotes, chunkRepository(), embeddingRepository(), indexManifestRepository(),
      stages, NoteChunker(), "pin", {}, { available }, chunk::invoke, { id -> val result = embed(id); afterEmbed(id); result }, checkpoint, full)
  }

  @Test fun freshStoreRecoversAllInterruptedStatesAndMoreThanFiftyWithoutChangingPrimaryData() = runTest {
    val before = (0..56).map { i -> noteRepository().create(note(title = "n$i", bodyMarkdown = "Fact $i", indexState = IndexState.entries[i % IndexState.entries.size])) }
    val tag = tagRepository().create(tag())
    noteTagRepository().add(before.first().id, tag.id, 100)
    reopenStore()
    pass(this).run()
    before.forEach { assertEquals(it.copy(indexState = IndexState.INDEXED), noteRepository().get(it.id)) }
    assertEquals(listOf(tag), noteTagRepository().tagsForNote(before.first().id))
    assertNull(indexManifestRepository().get()!!.lastFullIndexAt)
    reopenStore()
    assertEquals(57, noteRepository().listActive().count { it.indexState == IndexState.INDEXED })
  }

  @Test fun repairsLostVectorAndWrongChunkWithoutTouchingHealthyNote() = runTest {
    val first = noteRepository().create(note(bodyMarkdown = "First fact"))
    val second = noteRepository().create(note(bodyMarkdown = "Second fact"))
    pass(this).run()
    val healthyIds = chunkRepository().getForNote(second.id).map { it.id }
    val lost = chunkRepository().getForNote(first.id).first()
    embeddingRepository().deleteForChunk(lost.id)
    pass(this).run()
    assertNotEquals(lost.id, chunkRepository().getForNote(first.id).first().id)
    assertEquals(healthyIds, chunkRepository().getForNote(second.id).map { it.id })
    chunkRepository().replaceForNote(first.id, listOf(lost.copy(id=0, text="wrong", contentHash="wrong")))
    pass(this).run()
    assertEquals("First fact", chunkRepository().getForNote(first.id).first().text)
  }

  @Test fun versionDriftRebuildsEveryNoteEvenAfterFirstPassPublishesCurrentMarkers() = runTest {
    val ids = (1..3).map { noteRepository().create(note(bodyMarkdown="Fact $it")).id }
    pass(this).run()
    val oldIds = ids.map { chunkRepository().getForNote(it).first().id }
    indexManifestRepository().update { it!!.copy(embeddingModelId="old-pin", hnswIndexVersion=99) }
    pass(this).run()
    assertTrue(ids.indices.all { oldIds[it] != chunkRepository().getForNote(ids[it]).first().id })
    assertEquals("pin", indexManifestRepository().get()!!.embeddingModelId)
  }

  @Test fun missingModelChunksWithoutInferenceAndLaterTriggerRecoversBlankAndDeletedExcluded() = runTest {
    val active = noteRepository().create(note())
    val blank = noteRepository().create(note(bodyMarkdown=" "))
    val deleted = noteRepository().create(note()); noteRepository().softDelete(deleted.id, 4)
    pass(this, available=false).run()
    assertEquals(IndexState.CHUNKED, noteRepository().get(active.id)!!.indexState)
    assertEquals(IndexState.NOT_INDEXED, noteRepository().get(blank.id)!!.indexState)
    assertTrue(chunkRepository().getForNote(deleted.id).isEmpty())
    pass(this).run()
    assertEquals(IndexState.INDEXED, noteRepository().get(active.id)!!.indexState)
  }

  @Test fun firstAndSecondaryStateWriteFailuresAreContainedAndLaterNoteStillRepairs() = runTest {
    val bad = noteRepository().create(note(bodyMarkdown="Cannot write"))
    val good = noteRepository().create(note(bodyMarkdown="Can write"))
    val actual = noteRepository()
    val faulty = object : NoteRepository by actual {
      override suspend fun setIndexStateIfBodyUnchanged(id: Long, expectedBodyMarkdown: String, indexState: IndexState): Note? {
        if (id == bad.id) throw IOException("ENOSPC")
        return actual.setIndexStateIfBodyUnchanged(id, expectedBodyMarkdown, indexState)
      }
    }
    pass(this, runNotes=faulty).run()
    assertEquals(bad, actual.get(bad.id))
    assertEquals(IndexState.INDEXED, actual.get(good.id)!!.indexState)
    pass(this).run()
    assertEquals(bad.copy(indexState=IndexState.INDEXED), actual.get(bad.id))
  }

  @Test fun interruptedFullIntentSurvivesReopenAndFreshCoordinatorCompletesThenClearsIt() = runTest {
    val file = Files.createTempDirectory("rebuild-checkpoint").resolve("pending").toFile()
    try {
      val checkpoint = FileReindexCheckpoint(file)
      noteRepository().create(note())
      checkpoint.write(true)
      reopenStore()
      val chunk = IndexNoteUseCase(noteRepository(), chunkRepository(), indexManifestRepository(), NoteChunker())
      val embed = EmbedNoteUseCase(noteRepository(), chunkRepository(), embeddingRepository(), indexManifestRepository(),
        object : TextEmbedder { override suspend fun embed(input: EmbeddingInput) = FloatArray(768) { 1f } }, "pin")
      val full = LibraryReindexCoordinator(this, noteRepository(), indexManifestRepository(), stages,
        { true }, chunk::invoke, embed::invoke, checkpoint=checkpoint)
      pass(this, checkpoint=checkpoint, full=full).run(); advanceUntilIdle()
      assertEquals(ReindexPhase.COMPLETED, full.state.value.phase)
      assertFalse(checkpoint.pending())
      assertNotNull(indexManifestRepository().get()!!.lastFullIndexAt)
    } finally { file.delete(); file.parentFile.delete() }
  }

  @Test fun checkpointWriteFailurePreventsMutationAndExplicitCancelClearsIntent() = runTest {
    val initial = noteRepository().create(note())
    var pending = false
    val checkpoint = object : ReindexCheckpoint {
      override suspend fun pending() = pending
      override suspend fun write(value: Boolean) { if (value) throw IOException("ENOSPC"); pending=value }
    }
    val full = LibraryReindexCoordinator(this, noteRepository(), indexManifestRepository(), stages,
      { true }, { error("no chunk") }, { error("no embed") }, checkpoint=checkpoint)
    full.start(); advanceUntilIdle()
    assertEquals(ReindexPhase.FAILED, full.state.value.phase)
    assertEquals(initial, noteRepository().get(initial.id))
  }
  @Test fun manifestAndFailureMarkerWritesCannotEscapeAndRetryRepairs() = runTest {
    val original = noteRepository().create(note())
    val actual = noteRepository()
    val faultyNotes = object : NoteRepository by actual {
      override suspend fun setIndexStateIfBodyUnchanged(id: Long, expectedBodyMarkdown: String, indexState: IndexState): Note? {
        if (indexState == IndexState.FAILED) throw IOException("ENOSPC secondary")
        return actual.setIndexStateIfBodyUnchanged(id, expectedBodyMarkdown, indexState)
      }
    }
    val realManifest = indexManifestRepository()
    val brokenManifest = object : IndexManifestRepository by realManifest {
      override suspend fun update(transform: (IndexManifest?) -> IndexManifest): IndexManifest = throw IOException("ENOSPC manifest")
    }
    val chunk = IndexNoteUseCase(faultyNotes, chunkRepository(), brokenManifest, NoteChunker())
    assertEquals(IndexOutcome.FAILED, chunk(original.id).outcome)
    assertNotEquals(IndexState.INDEXED, actual.get(original.id)!!.indexState)
    assertNull(realManifest.get())
    pass(this).run()
    assertEquals(original.copy(indexState=IndexState.INDEXED),actual.get(original.id))
  }

  @Test fun explicitCancelClearsDurableIntentAndDoesNotResumeFullRun() = runTest {
    val file = Files.createTempDirectory("cancel-checkpoint").resolve("pending").toFile()
    try {
      noteRepository().create(note())
      val checkpoint = FileReindexCheckpoint(file)
      val full = LibraryReindexCoordinator(this, noteRepository(), indexManifestRepository(), stages,
        { true }, { awaitCancellation() }, { error("not reached") }, checkpoint=checkpoint)
      full.start(); runCurrent()
      assertTrue(checkpoint.pending())
      full.cancel(); advanceUntilIdle()
      assertEquals(ReindexPhase.CANCELLED, full.state.value.phase)
      assertFalse(checkpoint.pending())
      assertNull(indexManifestRepository().get()?.lastFullIndexAt)
    } finally { file.delete(); file.parentFile.delete() }
  }  @Test fun versionRepairResponsibilitySurvivesFirstPublishThenProcessInterruption() = runTest {
    val originals = (1..3).map { noteRepository().create(note(bodyMarkdown="Version fact $it")) }
    pass(this).run()
    val oldIds = originals.map { chunkRepository().getForNote(it.id).first().id }
    indexManifestRepository().update { it!!.copy(embeddingModelId="old-pin") }
    try {
      pass(this, afterEmbed = { throw CancellationException("process interruption after first publish") }).run()
      fail("Expected interruption")
    } catch (_: CancellationException) { }
    assertEquals("pin",indexManifestRepository().get()!!.embeddingModelId)
    assertEquals(IndexState.INDEXED,noteRepository().get(originals[0].id)!!.indexState)
    assertEquals(IndexState.STALE,noteRepository().get(originals[1].id)!!.indexState)
    reopenStore()
    pass(this).run()
    originals.indices.forEach { i ->
      assertNotEquals(oldIds[i],chunkRepository().getForNote(originals[i].id).first().id)
      assertEquals(originals[i].copy(indexState=IndexState.INDEXED),noteRepository().get(originals[i].id))
    }
  }

  @Test fun failedVersionRepairRemainsDurableAfterCurrentMarkersAndRecoversOnLaterLaunch() = runTest {
    val originals = (1..3).map { noteRepository().create(note(bodyMarkdown="Retry version $it")) }
    pass(this).run()
    val oldLastChunk = chunkRepository().getForNote(originals.last().id).first().id
    indexManifestRepository().update { it!!.copy(hnswIndexVersion=99) }
    val actual=noteRepository()
    val failing = object : NoteRepository by actual {
      override suspend fun setIndexStateIfBodyUnchanged(id: Long, expectedBodyMarkdown: String, indexState: IndexState): Note? {
        if(id == originals.last().id && indexState == IndexState.INDEXING) throw IOException("ENOSPC remaining note")
        return actual.setIndexStateIfBodyUnchanged(id,expectedBodyMarkdown,indexState)
      }
    }
    pass(this,runNotes=failing).run()
    assertEquals(EmbedNoteUseCase.HNSW_INDEX_VERSION,indexManifestRepository().get()!!.hnswIndexVersion)
    assertEquals(IndexState.STALE,actual.get(originals.last().id)!!.indexState)
    assertEquals(oldLastChunk,chunkRepository().getForNote(originals.last().id).first().id)
    reopenStore()
    pass(this).run()
    assertEquals(IndexState.INDEXED,noteRepository().get(originals.last().id)!!.indexState)
    assertNotEquals(oldLastChunk,chunkRepository().getForNote(originals.last().id).first().id)
  }

  @Test fun competingStageBeforeStartupCannotHideOlderVectorVersions() = runTest {
    val originals=(1..3).map { noteRepository().create(note(bodyMarkdown="Worker fact $it")) }
    pass(this).run()
    val oldIds=originals.map { chunkRepository().getForNote(it.id).first().id }
    indexManifestRepository().update { it!!.copy(chunkingVersion=99) }
    val guard=IndexVersionGuard(noteRepository(),indexManifestRepository(),"pin")
    val workerStages=IndexStageRunner(guard::invalidateOldVersions)
    val chunks=IndexNoteUseCase(noteRepository(),chunkRepository(),indexManifestRepository(),NoteChunker())
    val embed=EmbedNoteUseCase(noteRepository(),chunkRepository(),embeddingRepository(),indexManifestRepository(),
      object:TextEmbedder { override suspend fun embed(input:EmbeddingInput)=FloatArray(768){1f} },"pin")
    workerStages.run { chunks(originals.first().id); embed(originals.first().id) }
    assertEquals(NoteChunker.CHUNKER_VERSION,indexManifestRepository().get()!!.chunkingVersion)
    assertEquals(IndexState.STALE,noteRepository().get(originals.last().id)!!.indexState)
    reopenStore()
    pass(this).run()
    originals.indices.forEach { assertNotEquals(oldIds[it],chunkRepository().getForNote(originals[it].id).first().id) }
  }}
