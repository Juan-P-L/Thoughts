package com.thoughts.app.ai

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.di.EmbeddingModule
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.retrieval.MAX_CHUNKS_PER_NOTE
import com.thoughts.app.domain.retrieval.estimatedContextTokens
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in real-model check for the agreed Spanish/English hybrid-ranking expectation.
 *
 * Normal runs skip it twice over: without `-e thoughtsRealRetrieval 1` and without the pinned
 * EmbeddingGemma artifact in app-private storage. It never downloads; provisioning is manual:
 * ```
 * adb push <local>/embedding_gemma.task \
 *   /sdcard/Android/data/com.thoughts.app/files/models/embedding_gemma.task
 * ```
 * The pushed copy must be removed after the run because it is test provisioning, not app data. The
 * fixture is embedded through the production `EmbedNoteUseCase` and searched through the production
 * `HybridRetriever`, so the assertions cover the real HNSW index plus the real lexical scorer,
 * normalization, threshold, note cap and budget.
 */
@RunWith(AndroidJUnit4::class)
class RealHybridRetrievalDeviceTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val entryPoint: AiEntryPoint =
    EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)

  @Before
  fun requireOptIn() {
    assumeTrue(
      "Set -e thoughtsRealRetrieval 1 to run the real hybrid retrieval test",
      InstrumentationRegistry.getArguments().getString(ARG_REAL_RETRIEVAL) == "1",
    )
    clearLibrary()
    clearAiSetup()
  }

  @After
  fun cleanUp() {
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun theAgreedBilingualQuestionsRetrieveTheirExpectedSourceAndFact() = runBlocking {
    val pinned = entryPoint.pinnedModelPacks().first { it.role == ModelPackRole.EMBEDDING }
    val modelFile = File(FileModelPackFileStore.forContext(context).finalPath(pinned.fileName))
    assumeTrue(
      "Pinned embedding file is not provisioned at ${modelFile.absolutePath}",
      modelFile.isFile && modelFile.length() == pinned.sizeBytes,
    )

    seedInstalledModelPacks()

    val embedNote =
      EmbeddingModule.provideEmbedNoteUseCase(
        notesRepository(),
        entryPoint.chunkRepository(),
        entryPoint.embeddingRepository(),
        entryPoint.indexManifestRepository(),
        entryPoint.textEmbedder(),
        entryPoint.pinnedModelPacks(),
      )
    val seeded = seedRetrievalFixture(notesRepository(), entryPoint.chunkRepository(), embedNote)
    val retriever = entryPoint.hybridRetriever()

    for (case in retrievalFixtureQuestions) {
      val expected = seeded.first { source -> source.title == case.expectedTitle }

      val startedAt = System.nanoTime()
      val result = retriever.search(case.question, limit = TOP_K)
      val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000

      val rank = result.hits.indexOfFirst { hit -> hit.chunkId == expected.chunkId }
      val hit = result.hits.firstOrNull { candidate -> candidate.chunkId == expected.chunkId }
      val factPresent = hit?.text?.contains(case.expectedFact, ignoreCase = true) == true
      val chunksPerNote = result.hits.groupingBy { candidate -> candidate.noteId }.eachCount()
      val maxChunksPerNote = chunksPerNote.values.maxOrNull() ?: 0
      val contextTokens = result.hits.sumOf { candidate ->
        estimatedContextTokens(candidate.noteTitle, candidate.text)
      }
      // Only counts, identifiers, ranks, timings and the model version are logged: no question,
      // note or chunk text.
      val line =
        "language=${case.language} elapsed_ms=$elapsedMillis limit=$TOP_K " +
          "hits=${result.hits.size} lexical_candidates=${result.lexicalCandidateCount} " +
          "semantic_candidates=${result.semanticCandidateCount} " +
          "distinct_notes=${chunksPerNote.size} max_chunks_per_note=$maxChunksPerNote " +
          "context_tokens=$contextTokens model_version=${pinned.version} " +
          "expected_rank=$rank fact_present=$factPresent"
      Log.i(TAG, line)
      println("$TAG $line")

      assertTrue("${case.language}: hits must respect the limit", result.hits.size <= TOP_K)
      assertNotNull("${case.language}: '${expected.title}' was not in the top $TOP_K", hit)
      assertTrue(
        "${case.language}: expected source rank $rank must be inside the top $TOP_K",
        rank in 0 until TOP_K,
      )
      assertTrue(
        "${case.language}: the retrieved chunk must contain the expected supporting fact",
        factPresent,
      )
      assertTrue(
        "${case.language}: at most $MAX_CHUNKS_PER_NOTE chunks per note",
        maxChunksPerNote <= MAX_CHUNKS_PER_NOTE,
      )
    }
  }

  private companion object {
    const val TAG = "RealHybridRetrieval"
    const val ARG_REAL_RETRIEVAL = "thoughtsRealRetrieval"
    const val TOP_K = 3
  }
}
