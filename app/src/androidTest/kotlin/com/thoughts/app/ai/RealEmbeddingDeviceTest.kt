package com.thoughts.app.ai

import android.content.Context
import android.util.Log
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.domain.embedding.EMBEDDING_DIMENSIONS
import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.feature.ai.AiEntryPoint
import com.thoughts.app.notes.clearLibrary
import dagger.hilt.android.EntryPointAccessors
import java.io.File
import kotlin.math.sqrt
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Opt-in real-model check for the pinned EmbeddingGemma artifact.
 *
 * Normal runs skip it twice over: without `-e thoughtsRealEmbedding 1` and without the pinned file
 * in app-private storage. It never downloads; provisioning is manual:
 * ```
 * adb push <local>/embedding_gemma.task \
 *   /sdcard/Android/data/com.thoughts.app/files/models/embedding_gemma.task
 * ```
 * The pushed copy must be removed again after the run because it is large test provisioning, not app
 * data.
 */
@RunWith(AndroidJUnit4::class)
class RealEmbeddingDeviceTest {

  private val context: Context = ApplicationProvider.getApplicationContext()

  private val entryPoint: AiEntryPoint =
    EntryPointAccessors.fromApplication(context, AiEntryPoint::class.java)

  @Before
  fun requireOptIn() {
    assumeTrue(
      "Set -e thoughtsRealEmbedding 1 to run the real embedding test",
      InstrumentationRegistry.getArguments().getString(ARG_REAL_EMBEDDING) == "1",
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
  fun thePinnedArtifactEmbedsDocumentsAndQueriesWith768FiniteFloats() = runBlocking {
    val pinned = entryPoint.pinnedModelPacks().first { it.role == ModelPackRole.EMBEDDING }
    val modelFile = File(FileModelPackFileStore.forContext(context).finalPath(pinned.fileName))
    assumeTrue(
      "Pinned embedding file is not provisioned at ${modelFile.absolutePath}",
      modelFile.isFile && modelFile.length() == pinned.sizeBytes,
    )

    seedInstalledModelPacks()

    val embedder = entryPoint.textEmbedder()
    val document =
      EmbeddingInput(
        role = EmbeddingRole.DOCUMENT,
        title = "Launch plan",
        text = "The launch review is on Friday and needs two demos.",
      )

    val documentVector = embedder.embed(document)
    assertEquals(EMBEDDING_DIMENSIONS, documentVector.size)
    assertTrue("The document vector must be finite", documentVector.all { it.isFinite() })

    val queryVector =
      embedder.embed(
        EmbeddingInput(
          role = EmbeddingRole.QUERY,
          text = "When is the launch review?",
        ),
      )
    assertEquals(EMBEDDING_DIMENSIONS, queryVector.size)
    assertTrue("The query vector must be finite", queryVector.all { it.isFinite() })

    val repeatedVector = embedder.embed(document)
    assertEquals(EMBEDDING_DIMENSIONS, repeatedVector.size)

    val similarity = cosine(documentVector, repeatedVector)
    assertTrue("Identical inputs must be ~identical: $similarity", similarity > 0.999f)
    val documentQuerySimilarity = cosine(documentVector, queryVector)
    assertTrue(
      "A related pair must be a sane cosine, was $documentQuerySimilarity",
      documentQuerySimilarity > -1.0f && documentQuerySimilarity < 1.0f,
    )

    val line =
      "model_version=${pinned.version} dimensions=${documentVector.size} " +
        "cosine_similarity=${"%.5f".format(similarity)} " +
        "document_query_cosine=${"%.5f".format(documentQuerySimilarity)} " +
        "file_bytes=${modelFile.length()}"
    Log.i(TAG, line)
    println("$TAG $line")
  }

  private fun cosine(left: FloatArray, right: FloatArray): Float {
    var dot = 0.0
    var leftNorm = 0.0
    var rightNorm = 0.0
    for (index in left.indices) {
      dot += left[index].toDouble() * right[index].toDouble()
      leftNorm += left[index].toDouble() * left[index].toDouble()
      rightNorm += right[index].toDouble() * right[index].toDouble()
    }
    return (dot / (sqrt(leftNorm) * sqrt(rightNorm))).toFloat()
  }

  private companion object {
    const val TAG = "RealEmbeddingDevice"
    const val ARG_REAL_EMBEDDING = "thoughtsRealEmbedding"
  }
}
