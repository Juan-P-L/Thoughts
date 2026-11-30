package com.thoughts.app.ai.work

import com.thoughts.app.ai.download.FakeModelPackRepository
import com.thoughts.app.ai.download.FileModelPackFileStore
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.ModelPackRole
import com.thoughts.app.domain.model.ModelPackState
import com.thoughts.app.domain.model.toModelPack
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EmbeddingPackPreflightTest {
  @get:Rule val temporary = TemporaryFolder()
  private val packs = FakeModelPackRepository()
  private val pin = PinnedModelPacks.PRODUCTION.first { it.role == ModelPackRole.EMBEDDING }.copy(sizeBytes = 3)

  @Test fun requiresInstalledMatchingRowAndAnExactSizeFile() = runTest {
    val directory = temporary.newFolder()
    val preflight = EmbeddingPackPreflight(packs, FileModelPackFileStore(directory), listOf(pin))
    assertFalse(preflight.isAvailable())
    packs.upsert(pin.toModelPack(ModelPackState.INSTALLED))
    assertFalse(preflight.isAvailable())
    val file = File(directory, pin.fileName)
    file.writeBytes(byteArrayOf(1, 2))
    assertFalse(preflight.isAvailable())
    file.writeBytes(byteArrayOf(1, 2, 3))
    assertTrue(preflight.isAvailable())
    packs.upsert(pin.toModelPack(ModelPackState.INSTALLED).copy(version = "wrong"))
    assertFalse(preflight.isAvailable())
    packs.upsert(pin.toModelPack(ModelPackState.FAILED))
    assertFalse(preflight.isAvailable())
  }
}
