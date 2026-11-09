package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.ModelPackFormat
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackRuntime
import com.thoughts.app.domain.model.PinnedModelPack
import com.thoughts.app.domain.model.hasBlankPin
import com.thoughts.app.domain.model.isConfigured
import com.thoughts.app.domain.model.validationError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinnedModelPacksTest {

  @Test
  fun productionHasOneEntryPerRole() {
    val roles = PinnedModelPacks.PRODUCTION.map { it.role }

    assertEquals(listOf(ModelPackRole.LLM, ModelPackRole.EMBEDDING).toSet(), roles.toSet())
    assertEquals(roles.size, roles.distinct().size)
  }

  @Test
  fun productionEntriesAreValidAndEitherBlankOrFullyConfigured() {
    PinnedModelPacks.PRODUCTION.forEach { entry ->
      assertNull(entry.validationError())
      assertTrue(entry.hasBlankPin() xor entry.isConfigured())
      if (entry.hasBlankPin()) {
        assertEquals("", entry.sourceUrl)
        assertEquals("", entry.sha256)
        assertEquals(0L, entry.sizeBytes)
      }
    }
  }

  @Test
  fun productionShipsNoInventedOrPartialPin() {
    PinnedModelPacks.PRODUCTION.forEach { entry ->
      val hasAnyPinValue = entry.sourceUrl.isNotBlank() || entry.sha256.isNotBlank() || entry.sizeBytes != 0L
      if (!hasAnyPinValue) {
        assertTrue(entry.hasBlankPin())
      } else {
        assertTrue(entry.isConfigured())
      }
    }
  }

  @Test
  fun blankEntryIsValidButNotConfigured() {
    val entry = blankEntry()

    assertNull(entry.validationError())
    assertTrue(entry.hasBlankPin())
    assertFalse(entry.isConfigured())
  }

  @Test
  fun fullyConfiguredEntryIsValid() {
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

    assertNotNull(urlOnly.validationError())
    assertNotNull(shaOnly.validationError())
    assertNotNull(sizeOnly.validationError())
  }

  @Test
  fun invalidConfiguredValuesAreRejected() {
    assertNotNull(configuredEntry().copy(sourceUrl = "http://models.example.test/model.bin").validationError())
    assertNotNull(configuredEntry().copy(sha256 = "A".repeat(64)).validationError())
    assertNotNull(configuredEntry().copy(sha256 = "abc").validationError())
    assertNotNull(configuredEntry().copy(sizeBytes = 0).validationError())
    assertNotNull(configuredEntry().copy(sizeBytes = -5).validationError())
    assertNotNull(configuredEntry().copy(version = "").validationError())
    assertNotNull(configuredEntry().copy(fileName = "../escape.bin").validationError())
    assertNotNull(configuredEntry().copy(fileName = "dir/model.bin").validationError())
  }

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
}
