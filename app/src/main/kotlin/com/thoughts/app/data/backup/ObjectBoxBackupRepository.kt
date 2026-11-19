package com.thoughts.app.data.backup

import com.thoughts.app.data.di.IoDispatcher
import com.thoughts.app.data.objectbox.entity.AiJobEntity
import com.thoughts.app.data.objectbox.entity.AiResultEntity
import com.thoughts.app.data.objectbox.entity.AiSourceEntity
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.entity.IndexManifestEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.objectbox.entity.NoteTagEntity
import com.thoughts.app.data.objectbox.entity.TagEntity
import com.thoughts.app.domain.backup.BackupFormatException
import com.thoughts.app.domain.backup.BackupImportResult
import com.thoughts.app.domain.backup.BackupRepository
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.normalizeTagName
import com.thoughts.app.domain.repository.NoteRepository
import com.thoughts.app.domain.repository.NoteTagRepository
import com.thoughts.app.domain.repository.TagRepository
import io.objectbox.Box
import io.objectbox.BoxStore
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Callable
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.inject.Inject
import com.thoughts.app.domain.index.IndexRecovery
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class ObjectBoxBackupRepository @Inject constructor(
  private val store: BoxStore,
  private val noteRepository: NoteRepository,
  private val tagRepository: TagRepository,
  private val noteTagRepository: NoteTagRepository,
  @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
  private val recovery: IndexRecovery = IndexRecovery {},
  private val mutationGate: com.thoughts.app.domain.index.IndexMutationGate? = null,
) : BackupRepository {
  private val notes: Box<NoteEntity> = store.boxFor(NoteEntity::class.java)
  private val tags: Box<TagEntity> = store.boxFor(TagEntity::class.java)
  private val noteTags: Box<NoteTagEntity> = store.boxFor(NoteTagEntity::class.java)
  private val aiJobs: Box<AiJobEntity> = store.boxFor(AiJobEntity::class.java)
  private val aiResults: Box<AiResultEntity> = store.boxFor(AiResultEntity::class.java)
  private val aiSources: Box<AiSourceEntity> = store.boxFor(AiSourceEntity::class.java)
  private val chunks: Box<ChunkEntity> = store.boxFor(ChunkEntity::class.java)
  private val embeddings: Box<EmbeddingEntity> = store.boxFor(EmbeddingEntity::class.java)
  private val manifests: Box<IndexManifestEntity> = store.boxFor(IndexManifestEntity::class.java)
  private val json = Json { ignoreUnknownKeys = false; encodeDefaults = true }

  override suspend fun exportTo(output: OutputStream) = withContext(ioDispatcher) {
    val archive = store.callInTx(Callable { snapshot() })
    ZipOutputStream(output).use { zip ->
      zip.putNextEntry(ZipEntry(PAYLOAD_NAME))
      zip.write(json.encodeToString(BackupArchive.serializer(), archive).toByteArray(Charsets.UTF_8))
      zip.closeEntry()
    }
  }

  override suspend fun importFrom(input: InputStream): BackupImportResult = withContext(ioDispatcher) {
    val archive = try {
      readArchive(input).also(::validate)
    } catch (error: BackupFormatException) {
      throw error
    } catch (error: Exception) {
      throw BackupFormatException("The selected file is not a valid supported Thoughts backup.", error)
    }
    val restored = if (mutationGate == null) store.callInTx(Callable { restore(archive) })
      else mutationGate.run { store.callInTx(Callable { restore(archive) }) }
    restored.also {
      noteRepository.notifyExternalWrite()
      tagRepository.notifyExternalWrite()
      noteTagRepository.notifyExternalWrite()
      recovery.request()
    }
  }

  private fun snapshot(): BackupArchive = BackupArchive(
    schemaVersion = SCHEMA_VERSION,
    exportedAt = System.currentTimeMillis(),
    notes = notes.all.map {
      BackupNote(it.id, it.title, it.bodyMarkdown, it.origin, it.createdAt, it.updatedAt, it.deletedAt, it.aiResultId)
    },
    tags = tags.all.map { BackupTag(it.id, it.name, it.createdAt) },
    noteTags = noteTags.all.map { BackupNoteTag(it.id, it.noteId, it.tagId, it.createdAt) },
    aiJobs = aiJobs.all.map {
      BackupAiJob(
        it.id, it.action, it.scope, it.sourceNoteIds.toList(), it.presetId, it.userPrompt,
        it.llmModelVersion, it.embeddingModelVersion, it.promptTemplateVersion, it.createdAt, it.state, it.error,
      )
    },
    aiResults = aiResults.all.map {
      BackupAiResult(it.id, it.jobId, it.contentMarkdown, it.createdAt, it.savedNoteId, it.completedAt)
    },
    aiSources = aiSources.all.map {
      BackupAiSource(it.id, it.resultId, it.noteId, it.rank, it.excerpt, it.noteTitleSnapshot)
    },
  )

  private fun readArchive(input: InputStream): BackupArchive {
    val payload = ByteArrayOutputStream()
    ZipInputStream(input).use { zip ->
      val entry = zip.nextEntry ?: throw BackupFormatException("The backup ZIP is empty.")
      require(entry.name == PAYLOAD_NAME && !entry.isDirectory) {
        "The backup ZIP does not contain $PAYLOAD_NAME."
      }
      val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
      var total = 0L
      while (true) {
        val read = zip.read(buffer)
        if (read < 0) break
        total += read.toLong()
        require(total <= MAX_PAYLOAD_BYTES) { "The backup is larger than the supported 64 MiB limit." }
        payload.write(buffer, 0, read)
      }
      zip.closeEntry()
      require(zip.nextEntry == null) { "The backup ZIP contains unexpected extra files." }
    }
    return try {
      json.decodeFromString(BackupArchive.serializer(), payload.toByteArray().toString(Charsets.UTF_8))
    } catch (error: SerializationException) {
      throw BackupFormatException("The backup data is invalid or incomplete.", error)
    }
  }

  private fun validate(archive: BackupArchive) {
    require(archive.schemaVersion == SCHEMA_VERSION) { "This backup version is not supported." }
    require(archive.exportedAt >= 0) { "The backup timestamp is invalid." }
    uniqueIds("note", archive.notes.map { it.id })
    uniqueIds("tag", archive.tags.map { it.id })
    uniqueIds("note-tag link", archive.noteTags.map { it.id })
    uniqueIds("AI job", archive.aiJobs.map { it.id })
    uniqueIds("AI result", archive.aiResults.map { it.id })
    uniqueIds("AI source", archive.aiSources.map { it.id })

    val noteIds = archive.notes.mapTo(mutableSetOf()) { it.id }
    val tagIds = archive.tags.mapTo(mutableSetOf()) { it.id }
    val jobIds = archive.aiJobs.mapTo(mutableSetOf()) { it.id }
    val resultIds = archive.aiResults.mapTo(mutableSetOf()) { it.id }
    require(archive.tags.all { it.name.isNotBlank() } &&
      archive.tags.map { normalizeTagName(it.name) }.toSet().size == archive.tags.size) {
      "The backup contains duplicate tag names."
    }
    require(archive.noteTags.map { it.noteId to it.tagId }.toSet().size == archive.noteTags.size) {
      "The backup contains duplicate note-tag links."
    }
    archive.notes.forEach {
      require(it.origin == "USER" || it.origin == "AI") { "The backup contains an unknown note origin." }
      require(it.aiResultId == null || it.aiResultId in resultIds) { "A note refers to a missing AI result." }
    }
    archive.noteTags.forEach {
      require(it.noteId in noteIds && it.tagId in tagIds) { "A tag link refers to a missing note or tag." }
    }
    archive.aiJobs.forEach {
      require(it.action in ACTIONS && it.scope in SCOPES && it.state in JOB_STATES) {
        "The backup contains an unknown AI job value."
      }
    }
    archive.aiResults.forEach {
      require(it.jobId in jobIds) { "An AI result refers to a missing AI job." }
    }
    archive.aiSources.forEach {
      require(it.resultId in resultIds) { "An AI source refers to a missing AI result." }
    }
  }

  private fun restore(archive: BackupArchive): BackupImportResult {
    val noteIds = archive.notes.mapTo(mutableSetOf()) { it.id }
    val resultIds = archive.aiResults.mapTo(mutableSetOf()) { it.id }

    // ObjectBox rejects explicit IDs that are not below the store's internal ID sequence. A fresh
    // install starts at 1, so restoring a same-device backup (IDs 1..N) would otherwise fail on the
    // first row. Reserve each sequence up to the highest archived ID with disposable rows and delete
    // them: the sequence never decreases, so the explicit-ID writes below are accepted and
    // same-device upserts keep their IDs.
    reserveIds(notes, archive.notes.maxOfOrNull { it.id } ?: 0L) { NoteEntity() }
    reserveIds(tags, archive.tags.maxOfOrNull { it.id } ?: 0L) { index ->
      val placeholderName = "$ID_RESERVATION_PREFIX${System.nanoTime()}_$index"
      TagEntity(name = placeholderName, normalizedName = normalizeTagName(placeholderName))
    }
    reserveIds(noteTags, archive.noteTags.maxOfOrNull { it.id } ?: 0L) { NoteTagEntity() }
    reserveIds(aiJobs, archive.aiJobs.maxOfOrNull { it.id } ?: 0L) { AiJobEntity() }
    reserveIds(aiResults, archive.aiResults.maxOfOrNull { it.id } ?: 0L) { AiResultEntity() }
    reserveIds(aiSources, archive.aiSources.maxOfOrNull { it.id } ?: 0L) { AiSourceEntity() }

    removeLinksFor(noteIds)
    removeSourcesFor(resultIds)
    removeIndexFor(noteIds)

    archive.tags.forEach {
      val name = it.name.trim()
      tags.put(TagEntity(it.id, name, normalizeTagName(name), it.createdAt))
    }
    archive.notes.forEach {
      notes.put(
        NoteEntity(
          id = it.id,
          title = it.title,
          bodyMarkdown = it.bodyMarkdown,
          origin = it.origin,
          createdAt = it.createdAt,
          updatedAt = it.updatedAt,
          deletedAt = it.deletedAt,
          indexState = IndexState.NOT_INDEXED.name,
          aiResultId = it.aiResultId,
        ),
      )
    }
    archive.noteTags.forEach { noteTags.put(NoteTagEntity(it.id, it.noteId, it.tagId, it.createdAt)) }
    archive.aiJobs.forEach {
      aiJobs.put(
        AiJobEntity(
          it.id, it.action, it.scope, it.sourceNoteIds.toLongArray(), it.presetId, it.userPrompt,
          it.llmModelVersion, it.embeddingModelVersion, it.promptTemplateVersion, it.createdAt, it.state, it.error,
        ),
      )
    }
    archive.aiResults.forEach {
      aiResults.put(AiResultEntity(it.id, it.jobId, it.contentMarkdown, it.createdAt, it.savedNoteId, it.completedAt))
    }
    archive.aiSources.forEach {
      aiSources.put(AiSourceEntity(it.id, it.resultId, it.noteId, null, it.rank, it.excerpt, it.noteTitleSnapshot))
    }
    return BackupImportResult(archive.notes.size, archive.tags.size)
  }

  private fun removeLinksFor(noteIds: Set<Long>) {
    val ids = noteTags.all.filter { it.noteId in noteIds }.map { it.id }
    if (ids.isNotEmpty()) noteTags.removeByIds(ids)
  }

  private fun removeSourcesFor(resultIds: Set<Long>) {
    val ids = aiSources.all.filter { it.resultId in resultIds }.map { it.id }
    if (ids.isNotEmpty()) aiSources.removeByIds(ids)
  }

  private fun removeIndexFor(noteIds: Set<Long>) {
    if (noteIds.isEmpty()) return
    val chunkIds = chunks.all.filter { it.noteId in noteIds }.map { it.id }
    if (chunkIds.isNotEmpty()) {
      val embeddingIds = embeddings.all.filter { it.chunkId in chunkIds }.map { it.id }
      if (embeddingIds.isNotEmpty()) embeddings.removeByIds(embeddingIds)
      chunks.removeByIds(chunkIds)
    }
    // The manifest describes disposable derived data and is rebuilt with the imported notes.
    manifests.removeAll()
  }

  private fun uniqueIds(kind: String, ids: List<Long>) {
    require(ids.all { it in 1..MAX_RESTORABLE_ID } && ids.toSet().size == ids.size) {
      "The backup contains an invalid, out-of-range or duplicate $kind ID."
    }
  }

  /**
   * Advances [box]'s internal ID sequence past [highestId] by inserting and removing placeholder
   * rows, so a later `put` with an explicit archived ID is treated as an update/insert instead of
   * being rejected. Sequences never decrease, so the reservation survives the placeholder removal.
   */
  private fun <T> reserveIds(box: Box<T>, highestId: Long, createPlaceholder: (Int) -> T) {
    if (highestId <= 0L) return
    var assigned = box.put(createPlaceholder(0))
    val placeholders = mutableListOf(assigned)
    var index = 1
    while (assigned < highestId) {
      assigned = box.put(createPlaceholder(index++))
      placeholders += assigned
    }
    box.removeByIds(placeholders)
  }

  companion object {
    private const val SCHEMA_VERSION = 1
    private const val PAYLOAD_NAME = "backup.json"
    private const val MAX_PAYLOAD_BYTES = 64 * 1024 * 1024

    /**
     * Upper bound for archived IDs. Restoring an explicit ID advances ObjectBox's ID sequence one
     * step at a time, so unbounded values from untrusted input could stall the write transaction.
     * Real same-device backups stay far below this limit.
     */
    private const val MAX_RESTORABLE_ID = 1_000_000L
    private const val ID_RESERVATION_PREFIX = "__backup-id-reservation-"
    private val ACTIONS = setOf("SUMMARIZE", "PRESET", "GENERATE", "ASK")
    private val SCOPES = setOf("SELECTION", "LIBRARY")
    private val JOB_STATES = setOf("QUEUED", "RETRIEVING", "GENERATING", "STREAMING", "COMPLETED", "CANCELLED", "FAILED")
  }
}
