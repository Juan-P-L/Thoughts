package com.thoughts.app.ai.retrieval

import com.thoughts.app.data.ObjectBoxTestBase
import com.thoughts.app.data.objectbox.entity.ChunkEntity
import com.thoughts.app.data.objectbox.entity.NoteEntity
import com.thoughts.app.data.objectbox.mapper.toEntity
import com.thoughts.app.data.repository.ObjectBoxLexicalCorpusRepository
import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LexicalRetrievalPersistenceTest : ObjectBoxTestBase() {
  private fun corpus() = ObjectBoxLexicalCorpusRepository(store, dispatcher)
  private fun retriever() = ChunkLexicalRetriever(corpus(), indexManifestRepository(), dispatcher)

  @Test fun bilingualNamesDatesAccentlessAndTitleOnlyTermsFindTheExpectedSources() = runTest {
    val alice = seed("Alice Morgan launch", "Alice Morgan will launch Orion on 2026-11-16.")
    val lucia = seed("Reunión García", "📝 Lucía García presentará el proyecto Atlas el 18/11/2026.")
    val may = seed("May review", "The review is scheduled for May 2027.")
    val titleOnly = seed("Zephyr", "ordinary unrelated words")
    seed("Garden", "Water the roses and plant seeds.")
    seed("Cooking", "Simmer tomatoes with garlic.")
    for ((query, expected) in listOf(
      "When will Alice Morgan launch Orion?" to alice,
      "¿Cuándo presentará Lucia Garcia el proyecto Atlas?" to lucia,
      "May 2027 review" to may,
      "2026-11-16" to alice,
      "18/11/2026" to lucia,
      "zephyr" to titleOnly,
    )) {
      val hit = retriever().search(query).hits.first()
      assertEquals(query, expected.id, hit.noteId)
      assertEquals(expected.title, hit.noteTitle)
      assertEquals(expected.bodyMarkdown, hit.text)
      assertEquals(expected.bodyMarkdown.length, hit.endOffset)
      assertEquals(0, hit.startOffset)
      assertEquals(0, hit.ordinal)
      assertTrue(hit.chunkId > 0 && hit.score.isFinite() && hit.score > 0)
    }
    assertTrue(retriever().search("quasar").hits.isEmpty())
    assertEquals(6, retriever().search("quasar").scoredChunkCount)
  }

  @Test fun onlyCurrentChunkedAndIndexedNotesParticipateWithoutAnyVectors() = runTest {
    val included = mutableListOf<Long>()
    IndexState.entries.forEach { state ->
      val note = seed(state.name, "alpha", state)
      if (state == IndexState.CHUNKED || state == IndexState.INDEXED) included += note.id
    }
    val deleted = seed("Deleted", "alpha")
    noteRepository().softDelete(deleted.id, 100)
    chunkRepository().replaceForNote(9999, listOf(lexicalDocument(body = "alpha").chunk.copy(noteId = 9999)))
    val result = retriever().search("alpha")
    assertEquals(included.sorted(), result.hits.map { it.noteId }.sorted())
    assertEquals(2, result.scoredChunkCount)
    included.forEach { assertTrue(noteRepository().get(it)!!.indexState in setOf(IndexState.CHUNKED, IndexState.INDEXED)) }
  }

  @Test fun offsetsHashesTextAndVersionAreValidatedBeforeCorpusStatistics() = runTest {
    val valid = seed("Valid", "📝 alpha text")
    val base = lexicalDocument(body = valid.bodyMarkdown).chunk
    val invalid = listOf(
      base.copy(ordinal = -1), base.copy(indexVersion = 99), base.copy(startOffset = -1),
      base.copy(startOffset = 3, endOffset = 3), base.copy(endOffset = 999),
      base.copy(text = "different text"), base.copy(contentHash = "bad-hash"),
      base.copy(contentHash = base.contentHash.uppercase()),
    )
    invalid.forEachIndexed { i, chunk ->
      val note = noteRepository().create(note("Invalid $i", valid.bodyMarkdown, indexState = IndexState.CHUNKED))
      chunkRepository().replaceForNote(note.id, listOf(chunk.copy(noteId = note.id)))
    }
    val result = retriever().search("alpha")
    assertEquals(listOf(valid.id), result.hits.map { it.noteId })
    assertEquals(1, result.scoredChunkCount)
  }

  @Test fun titleBodyReplacementDeletionRestoreAndPurgeAreFreshOnEveryCall() = runTest {
    val note = seed("First", "alpha")
    val first = retriever()
    assertEquals(note.id, first.search("first").hits.single().noteId)
    noteRepository().update(note.copy(title = "Second"))
    assertTrue(first.search("first").hits.isEmpty())
    assertEquals("Second", first.search("second").hits.single().noteTitle)
    val changed = noteRepository().get(note.id)!!.copy(bodyMarkdown = "beta", indexState = IndexState.STALE)
    noteRepository().update(changed)
    assertTrue(first.search("alpha").hits.isEmpty())
    chunkRepository().replaceForNote(note.id, listOf(lexicalDocument(body = "beta").chunk.copy(noteId = note.id)))
    noteRepository().setIndexStateIfBodyUnchanged(note.id, "beta", IndexState.CHUNKED)
    assertEquals("beta", first.search("beta").hits.single().text)
    noteRepository().softDelete(note.id, 20)
    assertTrue(first.search("beta").hits.isEmpty())
    noteRepository().restore(note.id)
    assertEquals(note.id, first.search("beta").hits.single().noteId)
    noteRepository().purge(note.id)
    assertTrue(first.search("beta").hits.isEmpty())
  }

  @Test fun sourceAndLexicalMarkerSurviveReopeningTheStore() = runTest {
    val note = seed("García", "Atlas")
    val before = retriever().search("garcia")
    reopenStore()
    assertEquals(before, retriever().search("garcia"))
    assertEquals(1, indexManifestRepository().get()!!.lexicalScorerVersion)
    assertEquals(IndexState.CHUNKED, noteRepository().get(note.id)!!.indexState)
  }

  @Test fun coherentReadSnapshotRetainsSourcesWhileAnotherTransactionReplacesThem() = runTest {
    val source = seed("Old", "alpha")
    val adapter = corpus()
    val writer = Executors.newSingleThreadExecutor()
    try {
      store.callInReadTx(Callable {
        val before = runBlocking { adapter.snapshot() }
        writer.submit {
          store.runInTx {
            val notes = store.boxFor(NoteEntity::class.java)
            notes.put(source.copy(title = "New", bodyMarkdown = "beta").toEntity())
            val chunks = store.boxFor(ChunkEntity::class.java)
            chunks.removeAll()
            chunks.put(lexicalDocument(body = "beta").chunk.copy(id = 0, noteId = source.id).toEntity())
          }
        }.get(5, TimeUnit.SECONDS)
        assertEquals(before, runBlocking { adapter.snapshot() })
      })
      val after = adapter.snapshot().single()
      assertEquals("New", after.noteTitle)
      assertEquals("beta", after.chunk.text)
    } finally { writer.shutdownNow() }
  }

  @Test fun actualStorageFailurePropagatesInsteadOfReturningPartialHits() = runTest {
    seed("Source", "alpha")
    val reader = retriever()
    store.close()
    assertTrue(runCatching { reader.search("alpha") }.isFailure)
  }

  private suspend fun seed(title: String, body: String, state: IndexState = IndexState.CHUNKED): Note {
    val saved = noteRepository().create(note(title, body, indexState = state))
    chunkRepository().replaceForNote(saved.id, listOf(lexicalDocument(body = body).chunk.copy(noteId = saved.id)))
    return saved
  }
}
