package com.thoughts.app.data.backup

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.domain.model.AiAction
import com.thoughts.app.domain.model.AiJob
import com.thoughts.app.domain.model.AiJobState
import com.thoughts.app.domain.model.AiResult
import com.thoughts.app.domain.model.AiScope
import com.thoughts.app.domain.model.AiSource
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.NoteTag
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ObjectBoxBackupRepositoryTest : ObjectBoxTestBase() {
  @Test
  fun exportAndImportPreserveNotesTagsTimestampsAndAiProvenance() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val ai = aiRepository()
    val source = notes.create(note(title = "Source", bodyMarkdown = "Keep this", createdAt = 10, updatedAt = 20))
    val generated = notes.create(note(title = "Generated", bodyMarkdown = "Draft", createdAt = 30, updatedAt = 40))
    val tag = tags.create(tag("Course", createdAt = 5))
    links.add(source.id, tag.id, createdAt = 12)
    links.add(generated.id, tag.id, createdAt = 32)
    val job = ai.createJob(
      AiJob(
        action = AiAction.SUMMARIZE,
        scope = AiScope.SELECTION,
        sourceNoteIds = listOf(source.id),
        createdAt = 45,
        state = AiJobState.COMPLETED,
      ),
    )
    val result = ai.createResult(
      AiResult(jobId = job.id, contentMarkdown = "Draft", createdAt = 46, savedNoteId = generated.id, completedAt = 47),
    )
    notes.update(generated.copy(origin = NoteOrigin.AI, aiResultId = result.id, indexState = IndexState.INDEXED))
    ai.addSource(
      AiSource(
        resultId = result.id,
        noteId = source.id,
        chunkId = 900,
        rank = 1,
        excerpt = "Keep this",
        noteTitleSnapshot = "Source",
      ),
    )
    val chunk = chunkRepository().replaceForNote(source.id, listOf(chunk(source.id))).single()
    embeddingRepository().put(embedding(chunk.id))
    indexManifestRepository().upsert(
      IndexManifest(
        embeddingModelId = "embeddinggemma-300m",
        chunkingVersion = 1,
        lexicalScorerVersion = 1,
        hnswIndexVersion = 1,
      ),
    )

    val archiveBytes = ByteArrayOutputStream()
    backupRepository(notes, tags, links).exportTo(archiveBytes)

    notes.update(notes.get(source.id)!!.copy(title = "Local edit", updatedAt = 999))
    links.remove(source.id, tag.id)
    val unrelated = notes.create(note(title = "Created after export", createdAt = 60, updatedAt = 60))
    links.add(unrelated.id, tag.id, createdAt = 61)

    val restored = backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(archiveBytes.toByteArray()))

    assertEquals(2, restored.restoredNotes)
    assertEquals(1, restored.restoredTags)
    assertEquals("Source", notes.get(source.id)?.title)
    assertEquals(10L, notes.get(source.id)?.createdAt)
    assertEquals(20L, notes.get(source.id)?.updatedAt)
    assertEquals(IndexState.NOT_INDEXED, notes.get(source.id)?.indexState)
    assertEquals(NoteOrigin.AI, notes.get(generated.id)?.origin)
    assertEquals(result.id, notes.get(generated.id)?.aiResultId)
    assertEquals(listOf(tag.id), links.tagsForNote(source.id).map { it.id })
    assertEquals(listOf(tag.id), links.tagsForNote(generated.id).map { it.id })
    assertEquals(listOf(tag.id), links.tagsForNote(unrelated.id).map { it.id })
    assertEquals("Draft", ai.getResult(result.id)?.contentMarkdown)
    assertEquals(job.id, ai.getResult(result.id)?.jobId)
    assertEquals("Keep this", ai.sourcesForResult(result.id).single().excerpt)
    assertNull(ai.sourcesForResult(result.id).single().chunkId)
    assertTrue(chunkRepository().getForNote(source.id).isEmpty())
    assertNull(embeddingRepository().getByChunkAndModel(chunk.id, "embeddinggemma-300m"))
    assertNull(indexManifestRepository().get())
    assertEquals("Created after export", notes.get(unrelated.id)?.title)
  }

  @Test
  fun importEmitsRestoredRowsToNoteTagAndLinkObservers() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val noteEmissions = mutableListOf<List<Note>>()
    val tagEmissions = mutableListOf<List<Tag>>()
    val linkEmissions = mutableListOf<List<NoteTag>>()
    backgroundScope.launch(dispatcher) { notes.observeActive().collect { noteEmissions += it } }
    backgroundScope.launch(dispatcher) { tags.observeAll().collect { tagEmissions += it } }
    backgroundScope.launch(dispatcher) { links.observeAll().collect { linkEmissions += it } }

    val archived = notes.create(note(title = "Archived", bodyMarkdown = "Body", createdAt = 10, updatedAt = 20))
    val workTag = tags.create(tag("Work"))
    links.add(archived.id, workTag.id, createdAt = 12)
    val archiveBytes = ByteArrayOutputStream()
    backupRepository(notes, tags, links).exportTo(archiveBytes)

    notes.update(notes.get(archived.id)!!.copy(title = "Edited", updatedAt = 999))
    links.remove(archived.id, workTag.id)
    tags.delete(workTag.id)

    // The collectors were already subscribed before the import, so these are pre-import snapshots.
    assertEquals("Edited", noteEmissions.last().single { it.id == archived.id }.title)
    assertTrue(tagEmissions.last().isEmpty())
    assertTrue(linkEmissions.last().isEmpty())

    backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(archiveBytes.toByteArray()))

    assertEquals("Archived", noteEmissions.last().single { it.id == archived.id }.title)
    assertEquals(listOf(workTag.id), tagEmissions.last().map { it.id })
    assertEquals(listOf(archived.id to workTag.id), linkEmissions.last().map { it.noteId to it.tagId })
  }

  @Test
  fun unsupportedArchiveVersionIsRejectedBeforeDatabaseMutation() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val original = notes.create(note(title = "Current"))
    val bytes = ByteArrayOutputStream().also { backupRepository(notes, tags, links).exportTo(it) }.toByteArray()
    val archive = Json.decodeFromString(BackupArchive.serializer(), payload(bytes))
    val unsupported = zip(archive.copy(schemaVersion = 99))

    assertThrows<IllegalArgumentException> {
      kotlinx.coroutines.runBlocking {
        backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(unsupported))
      }
    }
    assertEquals("Current", notes.get(original.id)?.title)
  }

  @Test
  fun malformedZipIsRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val original = notes.create(note(title = "Keep"))

    assertThrows<Exception> {
      kotlinx.coroutines.runBlocking {
        backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(byteArrayOf(1, 2, 3)))
      }
    }
    assertEquals("Keep", notes.get(original.id)?.title)
  }

  @Test
  fun zipWithoutBackupPayloadIsRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)

    assertThrows<IllegalArgumentException> {
      kotlinx.coroutines.runBlocking {
        backupRepository(notes, tags, links).importFrom(
          ByteArrayInputStream(zipWithEntry("notes.json", "{}")),
        )
      }
    }
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
    assertNull(notes.get(101))
  }

  @Test
  fun emptyZipIsRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)
    val emptyZip = ByteArrayOutputStream().also { output -> ZipOutputStream(output).use { } }.toByteArray()

    assertThrows<IllegalArgumentException> {
      runBlocking { importFrom(notes, tags, links, emptyZip) }
    }
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
  }

  @Test
  fun duplicateIdsInsideAnOtherwiseValidArchiveAreRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(
        BackupNote(101, "First", "Body", "USER", 1, 2, null, null),
        BackupNote(101, "Second", "Body", "USER", 3, 4, null, null),
      ),
      tags = emptyList(),
      noteTags = emptyList(),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<IllegalArgumentException> {
      runBlocking { importFrom(notes, tags, links, zip(archive)) }
    }
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
    assertNull(notes.get(101))
  }

  @Test
  fun duplicateTagNamesAreRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = emptyList(),
      tags = listOf(BackupTag(102, "Work", 1), BackupTag(103, "work", 2)),
      noteTags = emptyList(),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<IllegalArgumentException> {
      runBlocking { importFrom(notes, tags, links, zip(archive)) }
    }
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
    assertNull(tags.get(102))
    assertNull(tags.get(103))
  }

  @Test
  fun duplicateNoteTagPairsAreRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(BackupNote(101, "Archive", "Body", "USER", 1, 2, null, null)),
      tags = listOf(BackupTag(102, "Work", 1)),
      noteTags = listOf(
        BackupNoteTag(103, noteId = 101, tagId = 102, createdAt = 1),
        BackupNoteTag(104, noteId = 101, tagId = 102, createdAt = 2),
      ),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<IllegalArgumentException> {
      runBlocking { importFrom(notes, tags, links, zip(archive)) }
    }
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
    assertNull(notes.get(101))
    assertNull(tags.get(102))
  }

  @Test
  fun invalidTagReferenceIsRejectedBeforeAnyArchiveRowIsWritten() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val original = notes.create(note(title = "Keep"))
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(BackupNote(101, "Archive", "Body", "USER", 1, 2, null, null)),
      tags = emptyList(),
      noteTags = listOf(BackupNoteTag(102, noteId = 101, tagId = 999, createdAt = 1)),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<IllegalArgumentException> {
      kotlinx.coroutines.runBlocking {
        backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(zip(archive)))
      }
    }
    assertEquals("Keep", notes.get(original.id)?.title)
    assertNull(notes.get(101))
    assertTrue(tags.listAll().isEmpty())
  }

  @Test
  fun tagNameCollisionRollsBackAllImportedRows() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val existing = notes.create(note(title = "Local"))
    tags.create(Tag(name = "Course", createdAt = 1))
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(BackupNote(101, "Archive", "Body", "USER", 1, 2, null, null)),
      tags = listOf(BackupTag(102, "course", 1)),
      noteTags = emptyList(),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<Exception> {
      kotlinx.coroutines.runBlocking {
        backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(zip(archive)))
      }
    }
    assertEquals("Local", notes.get(existing.id)?.title)
    assertNull(notes.get(101))
    assertNull(tags.findByName("course")?.let { if (it.id == 102L) it else null })
    assertEquals(1, tags.listAll().size)
  }

  @Test
  fun importIntoEmptyStoreRestoresNotesTagsAndLinks() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(
        BackupNote(1, "Imported A", "Body A", "USER", 10, 20, null, null),
        BackupNote(2, "Imported B", "Body B", "USER", 30, 40, null, null),
      ),
      tags = listOf(BackupTag(1, "Work", 5)),
      noteTags = listOf(BackupNoteTag(1, noteId = 1, tagId = 1, createdAt = 12)),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    val result = backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(zip(archive)))

    assertEquals(2, result.restoredNotes)
    assertEquals(1, result.restoredTags)
    assertEquals("Imported A", notes.get(1)?.title)
    assertEquals("Body B", notes.get(2)?.bodyMarkdown)
    assertEquals(listOf(1L), tags.listAll().map { it.id })
    assertEquals(listOf(1L), links.tagsForNote(1).map { it.id })
  }

  @Test
  fun importIntoEmptyStoreRestoresAiProvenanceWithOriginalIds() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val ai = aiRepository()
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(
        BackupNote(1, "Source", "Body", "USER", 10, 20, null, null),
        BackupNote(2, "Generated", "Draft note", "AI", 30, 40, null, 1),
      ),
      tags = listOf(BackupTag(1, "Work", 5)),
      noteTags = listOf(BackupNoteTag(1, noteId = 1, tagId = 1, createdAt = 12)),
      aiJobs = listOf(
        BackupAiJob(
          id = 1,
          action = "SUMMARIZE",
          scope = "SELECTION",
          sourceNoteIds = listOf(1),
          presetId = null,
          userPrompt = null,
          llmModelVersion = "llm-1",
          embeddingModelVersion = "emb-1",
          promptTemplateVersion = "pt-1",
          createdAt = 45,
          state = "COMPLETED",
          error = null,
        ),
      ),
      aiResults = listOf(BackupAiResult(1, jobId = 1, contentMarkdown = "Summary", createdAt = 46, savedNoteId = 2, completedAt = 47)),
      aiSources = listOf(BackupAiSource(1, resultId = 1, noteId = 1, rank = 1, excerpt = "Keep this", noteTitleSnapshot = "Source")),
    )

    backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(zip(archive)))

    assertEquals("Generated", notes.get(2)?.title)
    assertEquals(1L, notes.get(2)?.aiResultId)
    assertEquals(listOf(1L), ai.getJob(1)?.sourceNoteIds)
    assertEquals(1L, ai.getResult(1)?.jobId)
    assertEquals(2L, ai.getResult(1)?.savedNoteId)
    assertEquals("Summary", ai.getResult(1)?.contentMarkdown)
    val source = ai.sourcesForResult(1).single()
    assertEquals(1L, source.noteId)
    assertNull(source.chunkId)
  }

  @Test
  fun outOfRangeArchivedIdIsRejectedWithoutChangingTheLibrary() = runTest {
    val notes = noteRepository()
    val tags = tagRepository()
    val links = noteTagRepository()
    val (existingNote, existingTag) = seedLibrary(notes, tags, links)
    val archive = BackupArchive(
      schemaVersion = 1,
      exportedAt = 1,
      notes = listOf(BackupNote(1_000_001L, "Huge", "Body", "USER", 1, 2, null, null)),
      tags = emptyList(),
      noteTags = emptyList(),
      aiJobs = emptyList(),
      aiResults = emptyList(),
      aiSources = emptyList(),
    )

    assertThrows<IllegalArgumentException> {
      runBlocking { importFrom(notes, tags, links, zip(archive)) }
    }

    assertNull(notes.get(1_000_001L))
    assertLibraryUnchanged(notes, tags, links, existingNote, existingTag)
  }

  private fun backupRepository(
    notes: com.thoughts.app.domain.repository.NoteRepository,
    tags: com.thoughts.app.domain.repository.TagRepository,
    links: com.thoughts.app.domain.repository.NoteTagRepository,
  ) = ObjectBoxBackupRepository(store, notes, tags, links, dispatcher)

  private suspend fun seedLibrary(
    notes: NoteRepository,
    tags: TagRepository,
    links: NoteTagRepository,
  ): Pair<Note, Tag> {
    val existingNote = notes.create(note(title = "Keep"))
    val existingTag = tags.create(tag("Local"))
    links.add(existingNote.id, existingTag.id, createdAt = 1)
    return existingNote to existingTag
  }

  private suspend fun assertLibraryUnchanged(
    notes: NoteRepository,
    tags: TagRepository,
    links: NoteTagRepository,
    existingNote: Note,
    existingTag: Tag,
  ) {
    assertEquals(existingNote.title, notes.get(existingNote.id)?.title)
    assertEquals(listOf(existingTag.id), tags.listAll().map { it.id })
    assertEquals(listOf(existingTag.id), links.tagsForNote(existingNote.id).map { it.id })
  }

  private suspend fun importFrom(
    notes: NoteRepository,
    tags: TagRepository,
    links: NoteTagRepository,
    bytes: ByteArray,
  ) {
    backupRepository(notes, tags, links).importFrom(ByteArrayInputStream(bytes))
  }

  private fun zipWithEntry(name: String, content: String): ByteArray =
    ByteArrayOutputStream().also { output ->
      ZipOutputStream(output).use { zip ->
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
      }
    }.toByteArray()

  private fun payload(zipBytes: ByteArray): String = java.util.zip.ZipInputStream(ByteArrayInputStream(zipBytes)).use { zip ->
    zip.nextEntry
    zip.readBytes().toString(Charsets.UTF_8)
  }

  private fun zip(archive: BackupArchive): ByteArray = ByteArrayOutputStream().also { output ->
    ZipOutputStream(output).use { zip ->
      zip.putNextEntry(ZipEntry("backup.json"))
      zip.write(Json.encodeToString(BackupArchive.serializer(), archive).toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
  }.toByteArray()

  private fun <T : Throwable> assertThrows(type: Class<T>, block: () -> Unit) {
    try {
      block()
      throw AssertionError("Expected ${type.simpleName}")
    } catch (error: Throwable) {
      if (!type.isInstance(error)) throw error
    }
  }

  private inline fun <reified T : Throwable> assertThrows(noinline block: () -> Unit) = assertThrows(T::class.java, block)
}
