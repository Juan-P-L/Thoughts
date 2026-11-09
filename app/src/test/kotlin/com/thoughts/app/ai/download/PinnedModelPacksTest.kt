package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.hasBlankPin
import com.thoughts.app.domain.model.isConfigured
import com.thoughts.app.domain.model.isSafeModelPackFileName
import com.thoughts.app.domain.model.validationError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedModelPacksTest {

  @Test
  fun productionHasExactlyOneEntryPerRole() {
    val roles = PinnedModelPacks.PRODUCTION.map { it.role }

    assertEquals(2, roles.size)
    assertEquals(listOf(ModelPackRole.LLM, ModelPackRole.EMBEDDING).toSet(), roles.toSet())
    assertEquals(roles.size, roles.distinct().size)
  }

  @Test
  fun productionEntriesAreFullyConfigured() {
    PinnedModelPacks.PRODUCTION.forEach { entry ->
      assertNull("${entry.role} must be valid", entry.validationError())
      assertFalse("${entry.role} must not ship a blank pin", entry.hasBlankPin())
      assertTrue("${entry.role} must be fully configured", entry.isConfigured())
      assertTrue(entry.sourceUrl.startsWith(PRODUCTION_URL_PREFIX))
      assertTrue(entry.sourceUrl.startsWith("https://"))
      assertTrue(isSafeModelPackFileName(entry.fileName))
      assertTrue(SHA256_PATTERN.matches(entry.sha256))
      assertTrue("${entry.role} size must be positive", entry.sizeBytes > 0)
      assertEquals("Gemma Terms of Use", entry.license)
    }
  }

  @Test
  fun productionMatchesTheVerifiedModelPacksV1Release() {
    val llm = productionEntry(ModelPackRole.LLM)
    assertEquals(ModelPackRuntime.LITERT_LM, llm.runtime)
    assertEquals(ModelPackFormat.LITERTLM, llm.format)
    assertEquals("gemma-3-1b-it-int4-qat", llm.version)
    assertEquals("gemma3-1b-it-int4.litertlm", llm.fileName)
    assertEquals(584_417_280L, llm.sizeBytes)
    assertEquals(
      "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98be",
      llm.sha256,
    )
    assertEquals(PRODUCTION_URL_PREFIX + "gemma3-1b-it-int4.litertlm", llm.sourceUrl)

    val embedding = productionEntry(ModelPackRole.EMBEDDING)
    assertEquals(ModelPackRuntime.MEDIAPIPE_TEXT, embedding.runtime)
    assertEquals(ModelPackFormat.TFLITE, embedding.format)
    assertEquals("embeddinggemma-300m", embedding.version)
    assertEquals("embeddinggemma-300M_seq512_mixed-precision.tflite", embedding.fileName)
    assertEquals(179_132_472L, embedding.sizeBytes)
    assertEquals(
      "ad09e81557203cb0e177abf9bf8727dfe138a7d394aa0f70f0b2ed16432e121a",
      embedding.sha256,
    )
    assertEquals(PRODUCTION_URL_PREFIX + "embeddinggemma-300M_seq512_mixed-precision.tflite", embedding.sourceUrl)
  }

  @Test
  fun productionEmbeddingUsesTheRealTfliteArtifactAndLlmKeepsLitertlm() {
    val llm = productionEntry(ModelPackRole.LLM)
    val embedding = productionEntry(ModelPackRole.EMBEDDING)

    assertEquals(ModelPackFormat.LITERTLM, llm.format)
    assertTrue(llm.fileName.endsWith(".litertlm"))
    assertEquals(ModelPackFormat.TFLITE, embedding.format)
    assertTrue(embedding.fileName.endsWith(".tflite"))
    assertFalse(embedding.fileName.endsWith(".task"))
    assertFalse(llm.sourceUrl == embedding.sourceUrl)
    assertFalse(llm.fileName == embedding.fileName)
    assertFalse(llm.sha256 == embedding.sha256)
  }

  @Test
  fun blankEntryIsValidButNotConfigured() {
    val entry = blankEntry()

    assertNull(entry.validationError())
    assertTrue(entry.hasBlankPin())
    assertFalse(entry.isConfigured())
  }

  @Test
  fun fullyConfiguredSyntheticEntryIsValid() {
    val entry = configuredEntry()

    assertNull(entry.validationError())
    assertTrue(entry.isConfigured())
    assertFalse(entry.hasBlankPin())
  }

  @Test
  fun partiallyPinnedEntriesAreRejected() {
    val urlOnly = configuredEntry().copy(sha256 = "", sizeBytes = 0)
    val shaOnly = configuredEntry().copy(sourceUrl = "", sizeBytes = 0)
    val sizeOnly = configuredEntry().copy(sourceUrl = "", sha256 = "")
    val urlAndSha = configuredEntry().copy(sizeBytes = 0)
    val urlAndSize = configuredEntry().copy(sha256 = "")
    val shaAndSize = configuredEntry().copy(sourceUrl = "")

    listOf(urlOnly, shaOnly, sizeOnly, urlAndSha, urlAndSize, shaAndSize).forEach { entry ->
      assertNotNull(entry.validationError())
      assertFalse(entry.isConfigured())
    }
  }

  @Test
  fun invalidConfiguredValuesAreRejected() {
    assertNotNull(configuredEntry().copy(sourceUrl = "http://models.example.test/model.bin").validationError())
    assertNotNull(configuredEntry().copy(sourceUrl = "file:///models/model.bin").validationError())
    assertNotNull(configuredEntry().copy(sha256 = "A".repeat(64)).validationError())
    assertNotNull(configuredEntry().copy(sha256 = "abc").validationError())
    assertNotNull(
      configuredEntry().copy(sha256 = "1325ae366d31950f137c9c357b9fa89448b176d76998180c08ceaca78bba98b").validationError(),
    )
    assertNotNull(configuredEntry().copy(sizeBytes = 0).validationError())
    assertNotNull(configuredEntry().copy(sizeBytes = -5).validationError())
    assertNotNull(configuredEntry().copy(version = "").validationError())
    assertNotNull(configuredEntry().copy(fileName = "../escape.bin").validationError())
    assertNotNull(configuredEntry().copy(fileName = "dir/model.bin").validationError())
    assertNotNull(configuredEntry().copy(fileName = "dir\\model.bin").validationError())
  }

  private fun productionEntry(role: ModelPackRole): PinnedModelPack =
    PinnedModelPacks.PRODUCTION.single { it.role == role }

  private fun blankEntry(): PinnedModelPack = PinnedModelPack(
    role = ModelPackRole.LLM,
    runtime = ModelPackRuntime.LITERT_LM,
    format = ModelPackFormat.LITERTLM,
    version = "1",
    fileName = "model.litertlm",
    sizeBytes = 0,
    sha256 = "",
    sourceUrl = "",
    license = "test",
  )

  private fun configuredEntry(): PinnedModelPack = blankEntry().copy(
    sourceUrl = "https://models.example.test/model.litertlm",
    sha256 = "a".repeat(64),
    sizeBytes = 10,
  )

  private companion object {
    const val PRODUCTION_URL_PREFIX =
      "https://github.com/Juan-P-L/Thoughts-model-packs/releases/download/model-packs-v1/"

    val SHA256_PATTERN = Regex("[0-9a-f]{64}")
  }
}
