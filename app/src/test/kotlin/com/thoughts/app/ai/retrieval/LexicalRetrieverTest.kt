package com.thoughts.app.ai.retrieval

import com.thoughts.app.ai.indexing.FakeIndexManifestRepository
import com.thoughts.app.domain.model.IndexManifest
import com.thoughts.app.domain.repository.LexicalCorpusRepository
import com.thoughts.app.domain.repository.LexicalDocument
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LexicalRetrieverTest {
  @Test fun zeroTokenQueriesBypassAllStorageAndVersionPublication() = runTest {
    val corpus = RecordingCorpus(listOf(lexicalDocument()))
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    for (query in listOf("", "#?!", "the y el and")) {
      assertTrue(retriever.search(query).hits.isEmpty())
    }
    assertEquals(0, corpus.reads)
    assertNull(manifests.manifest)
  }

  @Test fun invalidLimitsFailBeforeStorage() = runTest {
    val corpus = RecordingCorpus(emptyList())
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    listOf(-1, 0, 21, Int.MAX_VALUE).forEach {
      assertTrue(runCatching { retriever.search("alpha", it) }.exceptionOrNull() is IllegalArgumentException)
    }
    assertEquals(0, corpus.reads)
    assertNull(manifests.manifest)
  }

  @Test fun defaultAndMaximumLimitAreAppliedWithoutTruncatingStatistics() = runTest {
    val corpus = RecordingCorpus((1L..25).map { lexicalDocument(it) })
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    assertEquals(8, retriever.search("alpha").hits.size)
    val result = retriever.search("alpha", 20)
    assertEquals(20, result.hits.size)
    assertEquals(25, result.scoredChunkCount)
    assertEquals(1, result.scorerVersion)
  }

  @Test fun emptyCorpusDoesNotPublishAndNoMatchNonemptyCorpusPublishesNeutralManifest() = runTest {
    val corpus = RecordingCorpus(emptyList())
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    assertEquals(0, retriever.search("alpha").scoredChunkCount)
    assertNull(manifests.manifest)
    corpus.documents = listOf(lexicalDocument())
    assertTrue(retriever.search("quasar").hits.isEmpty())
    assertEquals(IndexManifest("", 0, 1, 0), manifests.manifest)
  }

  @Test fun markerPreservesAllOtherFieldsAndNeverDowngradesANewerVersion() = runTest {
    val manifests = FakeIndexManifestRepository()
    val existing = IndexManifest("model-version", 4, 7, 9, 123, 456)
    manifests.manifest = existing
    val retriever = ChunkLexicalRetriever(RecordingCorpus(listOf(lexicalDocument())), manifests, StandardTestDispatcher(testScheduler))
    retriever.search("alpha")
    assertEquals(existing, manifests.manifest)
    assertTrue(manifests.upserts.isEmpty())
  }

  @Test fun questionBodyAndTitleUseTheSameTokenizerAndOriginalSourcesAreMapped() = runTest {
    val source = lexicalDocument(5, "📝 Lucía García presentará Atlas el 18/11/2026.", "Reunión García", 3)
    val corpus = RecordingCorpus(listOf(source, lexicalDocument(6, "gardening plants")))
    val result = ChunkLexicalRetriever(corpus, FakeIndexManifestRepository(), StandardTestDispatcher(testScheduler))
      .search("¿Cuándo presentará Lucia GARCIA Atlas?")
    val hit = result.hits.first()
    assertEquals(5L, hit.chunkId)
    assertEquals(3L, hit.noteId)
    assertEquals(source.noteTitle, hit.noteTitle)
    assertEquals(source.chunk.text, hit.text)
    assertEquals(0, hit.startOffset)
    assertEquals(source.chunk.text.length, hit.endOffset)
    assertTrue(hit.score.isFinite() && hit.score > 0)
  }

  @Test fun corpusFailuresPropagateWithoutPublishingAMarker() = runTest {
    val failure = IllegalStateException("storage unavailable")
    val corpus = RecordingCorpus(emptyList()).apply { error = failure }
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    assertPropagated(failure, runCatching { retriever.search("alpha") }.exceptionOrNull())
    assertNull(manifests.manifest)
  }

  @Test fun cancellationBeforeReadingAndDuringTheSnapshotPublishesNothing() = runTest {
    val corpus = RecordingCorpus(listOf(lexicalDocument()))
    val manifests = FakeIndexManifestRepository()
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    val cancelled = Job().apply { cancel() }
    assertTrue(runCatching { withContext(cancelled) { retriever.search("alpha") } }.exceptionOrNull() is CancellationException)
    assertEquals(0, corpus.reads)
    val cancellation = CancellationException("cancelled read")
    corpus.error = cancellation
    assertPropagated(cancellation, runCatching { retriever.search("alpha") }.exceptionOrNull())
    assertNull(manifests.manifest)
  }

  @Test fun cancellationDuringScoringNeverReturnsOrPublishesPartialResults() = runTest {
    val manifests = FakeIndexManifestRepository()
    val corpus = RecordingCorpus((1L..20).map { lexicalDocument(it) })
    val job = Job()
    var accesses = 0
    // A read-only list cancels its caller partway through the actual scorer traversal.
    corpus.documents = object : AbstractList<LexicalDocument>() {
      override val size = 20
      override fun get(index: Int): LexicalDocument {
        if (++accesses == 5) job.cancel()
        return lexicalDocument(index + 1L)
      }
    }
    val retriever = ChunkLexicalRetriever(corpus, manifests, StandardTestDispatcher(testScheduler))
    assertTrue(runCatching { withContext(job) { retriever.search("alpha") } }.exceptionOrNull() is CancellationException)
    assertNull(manifests.manifest)
  }

  @Test fun markerTransformSeesChangesCommittedImmediatelyBeforeIt() = runTest {
    val manifests = FakeIndexManifestRepository()
    val latest = IndexManifest("new-model", 3, 0, 5, 21, 34)
    manifests.beforeUpdate = { manifests.manifest = latest }
    ChunkLexicalRetriever(RecordingCorpus(listOf(lexicalDocument())), manifests, StandardTestDispatcher(testScheduler)).search("alpha")
    assertEquals(latest.copy(lexicalScorerVersion = 1), manifests.manifest)
  }

  private fun assertPropagated(expected: Throwable, actual: Throwable?) {
    // Coroutine stack-trace recovery may copy the exception and retain the original as its cause.
    assertEquals(expected.javaClass, actual?.javaClass)
    assertEquals(expected.message, actual?.message)
    assertTrue(generateSequence(actual) { it.cause }.any { it === expected })
  }

  private class RecordingCorpus(var documents: List<LexicalDocument>) : LexicalCorpusRepository {
    var reads = 0
    var error: Throwable? = null
    override suspend fun snapshot(): List<LexicalDocument> {
      reads++
      error?.let { throw it }
      return documents
    }
  }
}
