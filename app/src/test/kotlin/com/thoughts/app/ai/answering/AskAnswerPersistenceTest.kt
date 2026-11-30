package com.thoughts.app.ai.answering

import com.thoughts.app.ai.prompting.AskPrompt
import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.data.objectbox.entity.*
import com.thoughts.app.domain.ai.*
import com.thoughts.app.domain.inference.*
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.retrieval.*
import java.security.MessageDigest
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class AskAnswerPersistenceTest : ObjectBoxTestBase() {
  // ObjectBox caches read transactions per thread. This dedicated IO owner releases its caches
  // before the base fixture closes the store on the JUnit thread.
  private val readDispatcher = java.util.concurrent.Executors.newSingleThreadExecutor().asCoroutineDispatcher()
  private fun safeNotes() = com.thoughts.app.data.repository.NoteRepositoryImpl(store, readDispatcher)
  private fun safeChunks() = com.thoughts.app.data.repository.ChunkRepositoryImpl(store, readDispatcher)
  @org.junit.After fun closeReadOwner() {
    runBlocking { withContext(readDispatcher) { store.closeThreadResources() } }
    readDispatcher.close()
  }

  private var hits = emptyList<HybridChunk>()
  private val requests = mutableListOf<LanguageModelRequest>()
  private var retrievalCalls = 0
  private var answer = "The launch review is on Friday."
  private val engine = object : LlmEngine {
    override fun generate(request: LanguageModelRequest): Flow<String> {
      requests += request
      return flowOf(answer)
    }
  }
  private fun generator(llm: LlmEngine = engine, retrieval: HybridRetriever = object : HybridRetriever {
    override suspend fun search(question: String, limit: Int): HybridSearchResult {
      retrievalCalls++; return HybridSearchResult(hits, hits.size, hits.size)
    }
  }) = LlmAskAnswerGenerator(retrieval, safeNotes(), safeChunks(), llm)

  private suspend fun seed(title: String = "Launch plan", text: String = "The launch review is on Friday and needs two demos."): HybridChunk {
    val note = safeNotes().create(note(title, text, indexState = IndexState.CHUNKED))
    val hash = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    val chunk = safeChunks().replaceForNote(note.id, listOf(Chunk(noteId = note.id, ordinal = 0, text = text,
      startOffset = 0, endOffset = text.length, contentHash = hash, indexVersion = CURRENT_CHUNK_VERSION))).single()
    return HybridChunk(chunk.id, note.id, title, 0, text, 0, text.length, 0.9, 1.0, 1.0)
  }
  private suspend fun completed(language: String = "en", question: String = "When is the launch review?"): AskEvent.Completed =
    generator().generate(AskRequest(question, language)).toList().filterIsInstance<AskEvent.Completed>().single()

  @Test fun supportedBilingualRequestsHaveExactSourcesNoHistoryAndNoWrites() = runTest {
    val hit = seed(); hits = listOf(hit, hit)
    val before = listOf(store.boxFor(NoteEntity::class.java).count(), store.boxFor(ChunkEntity::class.java).count(),
      store.boxFor(AiJobEntity::class.java).count(), store.boxFor(AiResultEntity::class.java).count(), store.boxFor(AiSourceEntity::class.java).count())
    for (language in listOf("en", "es", "en")) {
      answer = if (language == "es") "La revisión es el viernes." else "The review is on Friday."
      val result = completed(language, "Question-$language-${requests.size}")
      assertEquals(listOf(hit.noteId), result.sources.map { it.noteId })
      assertEquals(listOf(hit.chunkId), result.sources.single().chunkIds)
      assertEquals(answer, result.markdown)
      assertTrue(requests.last().systemInstruction.contains(if (language == "es") "español" else "English"))
      if (requests.size > 1) assertFalse(requests.last().prompt.contains("Question-en-0"))
    }
    assertEquals(3, retrievalCalls)
    assertEquals(before, listOf(store.boxFor(NoteEntity::class.java).count(), store.boxFor(ChunkEntity::class.java).count(),
      store.boxFor(AiJobEntity::class.java).count(), store.boxFor(AiResultEntity::class.java).count(), store.boxFor(AiSourceEntity::class.java).count()))
  }

  @Test fun emptyLibraryFixedRefusalDoesNotInvokeEngine() = runTest {
    for (language in listOf("en", "es")) {
      val result = completed(language)
      assertEquals(AskPrompt.refusal(language), result.markdown); assertTrue(result.sources.isEmpty())
    }
    assertTrue(requests.isEmpty())
  }

  @Test fun deletedAndStaleAndWrongIdentityChunksAreExcluded() = runTest {
    val deleted = seed(); safeNotes().softDelete(deleted.noteId, 3_000)
    val edited = seed(); val editedNote = safeNotes().get(edited.noteId)!!
    safeNotes().update(editedNote.copy(bodyMarkdown = "Changed", indexState = IndexState.STALE))
    val wrong = seed(); val valid = seed()
    hits = listOf(deleted, edited, wrong.copy(text = "Invented"), valid)
    val result = completed()
    assertEquals(listOf(valid.chunkId), result.sources.flatMap { it.chunkIds })
    assertFalse(requests.single().prompt.contains("Invented"))
  }

  @Test fun wrongHashAndVersionAndOffsetsAreNotUsableContext() = runTest {
    val hit = seed(); val chunk = safeChunks().getByIds(listOf(hit.chunkId)).single()
    for (bad in listOf(chunk.copy(contentHash = "bad"), chunk.copy(indexVersion = 999), chunk.copy(startOffset = -1))) {
      val replaced = safeChunks().replaceForNote(hit.noteId, listOf(bad.copy(id = 0))).single()
      hits = listOf(hit.copy(chunkId = replaced.id, startOffset = replaced.startOffset))
      assertEquals(AskPrompt.EN_REFUSAL, completed().markdown)
    }
    assertTrue(requests.isEmpty())
  }

  @Test fun titlesAreCurrentAtAssemblyThenFrozenDuringGeneration() = runTest {
    val hit = seed(); val note = safeNotes().get(hit.noteId)!!
    safeNotes().update(note.copy(title = "Current title")); hits = listOf(hit)
    val llm = object : LlmEngine { override fun generate(request: LanguageModelRequest) = flow {
      requests += request
      safeNotes().update(note.copy(title = "Later title"))
      emit("Friday")
    } }
    val result = generator(llm).generate(AskRequest("When?", "en")).toList().filterIsInstance<AskEvent.Completed>().single()
    assertEquals("Current title", result.sources.single().title)
    assertTrue(requests.single().prompt.contains("Current title")); assertFalse(requests.single().prompt.contains("Later title"))
  }

  @Test fun relatedButNonansweringContextUsesStrictPromptAndExactRefusalClaimsNoSources() = runTest {
    hits = listOf(seed()); answer = AskPrompt.EN_REFUSAL
    val result = completed(question = "How many attendees will attend the launch review?")
    assertEquals(1, requests.size); assertEquals(AskPrompt.EN_REFUSAL, result.markdown); assertTrue(result.sources.isEmpty())
    assertTrue(requests.single().systemInstruction.contains("Never use outside knowledge"))
  }

  @Test fun overlongQuestionFailsBeforeRetrievalAndEngine() = runTest {
    val result = generator().generate(AskRequest("q".repeat(9_000), "en")).toList()
    assertEquals(listOf(AskEvent.Failed(AskFailure.REQUEST_TOO_LONG)), result)
    assertEquals(0, retrievalCalls); assertTrue(requests.isEmpty())
  }

  @Test fun engineFailureAndBlankOutputHaveTypedFailureWithoutCompletion() = runTest {
    hits = listOf(seed())
    for ((error, reason) in listOf(LlmUnavailableException("private") to AskFailure.UNAVAILABLE, IllegalStateException("private") to AskFailure.GENERATION)) {
      val llm = object : LlmEngine { override fun generate(request: LanguageModelRequest) = flow<String> { emit("Partial"); throw error } }
      val events = generator(llm).generate(AskRequest("When?", "en")).toList()
      assertEquals(AskEvent.Failed(reason), events.last()); assertTrue(events.none { it is AskEvent.Completed })
    }
    answer = "   "; assertEquals(AskEvent.Failed(AskFailure.GENERATION), generator().generate(AskRequest("When?", "en")).toList().last())
  }

  @Test fun retrievalFailureIsNotNoContextAndCancellationPropagates() = runTest {
    val broken = object : HybridRetriever { override suspend fun search(question: String, limit: Int): HybridSearchResult = error("private") }
    assertEquals(AskEvent.Failed(AskFailure.RETRIEVAL), generator(retrieval = broken).generate(AskRequest("When?", "en")).toList().last())
    val cancelled = object : HybridRetriever { override suspend fun search(question: String, limit: Int): HybridSearchResult = throw CancellationException("cancel") }
    try { generator(retrieval = cancelled).generate(AskRequest("When?", "en")).toList(); fail("Cancellation swallowed") } catch (_: CancellationException) { }
  }
  @Test fun wholeContextThatCannotFitReturnsFixedRefusalWithoutEngine() = runTest {
    hits = listOf(seed(title = "t".repeat(8_000)))
    assertEquals(AskPrompt.EN_REFUSAL, completed().markdown); assertTrue(requests.isEmpty())
  }

  @Test fun cancellationClosesActiveProducerAndNeverCompletes() = runTest {
    hits = listOf(seed())
    val started = CompletableDeferred<Unit>(); var closed = false
    val llm = object : LlmEngine { override fun generate(request: LanguageModelRequest) = flow {
      try { emit("Partial"); started.complete(Unit); awaitCancellation() } finally { closed = true }
    } }
    val collected = mutableListOf<AskEvent>()
    val job = launch { generator(llm).generate(AskRequest("When?", "en")).toList(collected) }
    started.await(); job.cancelAndJoin()
    assertTrue(closed); assertTrue(collected.none { it is AskEvent.Completed || it is AskEvent.Failed })
  }

  @Test fun outputIsBoundedEvenWhenAFakeRuntimeIgnoresTokenCap() = runTest {
    hits = listOf(seed()); answer = "x".repeat(6_000)
    val result = completed()
    assertEquals(AskPrompt.OUTPUT_TOKENS * 4, result.markdown.length)
  }

  @Test fun answeringAndContextualRefusalPreserveNoteTextTimesTagsAndExistingProvenance() = runTest {
    val hit = seed(); hits = listOf(hit)
    val noteBox = store.boxFor(NoteEntity::class.java)
    val sourceNote = noteBox.get(hit.noteId)
    sourceNote.origin = NoteOrigin.AI.name; sourceNote.aiResultId = 71
    noteBox.put(sourceNote)
    val tagBox = store.boxFor(TagEntity::class.java)
    val tag = TagEntity(name = "Work", normalizedName = "work", createdAt = 17)
    tagBox.put(tag)
    val links = store.boxFor(NoteTagEntity::class.java)
    links.put(NoteTagEntity(noteId = hit.noteId, tagId = tag.id, createdAt = 19))
    val provenance = store.boxFor(AiSourceEntity::class.java)
    provenance.put(AiSourceEntity(resultId = 71, noteId = hit.noteId, chunkId = hit.chunkId,
      rank = 1, excerpt = "Friday", noteTitleSnapshot = "Original title"))
    val beforeNote = noteBox.get(hit.noteId).copy()
    val beforeChunks = store.boxFor(ChunkEntity::class.java).all
    val beforeTags = tagBox.all
    val beforeLinks = links.all
    val beforeProvenance = provenance.all
    for (language in listOf("en", "es")) {
      answer = if (language == "en") "Friday" else "Viernes"
      assertEquals(listOf(hit.noteId), completed(language).sources.map { it.noteId })
      answer = AskPrompt.refusal(language)
      assertTrue(completed(language, "How many attendees?").sources.isEmpty())
    }
    assertEquals(beforeNote, noteBox.get(hit.noteId))
    assertEquals(beforeChunks, store.boxFor(ChunkEntity::class.java).all)
    assertEquals(beforeTags, tagBox.all)
    assertEquals(beforeLinks, links.all)
    assertEquals(beforeProvenance, provenance.all)
    assertEquals(0, store.boxFor(AiJobEntity::class.java).count())
    assertEquals(0, store.boxFor(AiResultEntity::class.java).count())
  }

}
