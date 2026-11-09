package com.thoughts.app.ai.download

import com.thoughts.app.domain.model.isSafeModelPackFileName
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileModelPackFileStoreTest {
  private lateinit var directory: File

  @Before
  fun setUp() {
    directory = Files.createTempDirectory("model-pack-file-store").toFile()
  }

  @After
  fun tearDown() {
    directory.deleteRecursively()
  }

  @Test
  fun appendsSizesTruncatesAndDeletes() {
    val store = FileModelPackFileStore(directory)

    assertEquals(0L, store.partialSize("model.bin"))
    assertNull(store.finalSize("model.bin"))

    store.append("model.bin", byteArrayOf(1, 2, 3))
    store.append("model.bin", byteArrayOf(4, 5))
    assertEquals(5L, store.partialSize("model.bin"))

    store.truncatePartial("model.bin")
    assertEquals(0L, store.partialSize("model.bin"))

    store.append("model.bin", byteArrayOf(9))
    store.deletePartial("model.bin")
    assertEquals(0L, store.partialSize("model.bin"))
  }

  @Test
  fun streamsSha256ForPartialAndFinalFiles() {
    val store = FileModelPackFileStore(directory)
    store.append("model.bin", "abc".toByteArray())

    assertEquals(SHA256_ABC, store.sha256OfPartial("model.bin"))

    File(directory, "model.bin").writeBytes("abc".toByteArray())
    assertEquals(SHA256_ABC, store.sha256OfFinal("model.bin"))
  }

  @Test
  fun installReplacesTheOldFinalOnlyAfterVerification() {
    val store = FileModelPackFileStore(directory)
    File(directory, "model.bin").writeBytes("old".toByteArray())
    store.append("model.bin", "new".toByteArray())

    store.install("model.bin")

    assertEquals("new", File(directory, "model.bin").readText())
    assertEquals(3L, store.finalSize("model.bin"))
    assertFalse(File(directory, "model.bin.part").exists())
  }

  @Test
  fun installFailsWhenThePartialIsMissing() {
    val store = FileModelPackFileStore(directory)

    assertThrows(java.io.IOException::class.java) { store.install("model.bin") }
  }

  @Test
  fun createsTheModelsDirectoryOnlyWhenUsed() {
    val models = File(directory, "models")
    val store = FileModelPackFileStore(models)
    assertFalse(models.exists())

    store.append("model.bin", byteArrayOf(1))

    assertTrue(models.isDirectory)
    assertEquals(1L, store.partialSize("model.bin"))
  }

  @Test
  fun rejectsTraversalUnsafeFileNames() {
    val store = FileModelPackFileStore(directory)

    assertFalse(isSafeModelPackFileName("../escape.bin"))
    assertFalse(isSafeModelPackFileName("dir/model.bin"))
    assertFalse(isSafeModelPackFileName("dir\\model.bin"))
    assertFalse(isSafeModelPackFileName(".."))
    assertTrue(isSafeModelPackFileName("gemma3-1b-it-int4.litertlm"))

    assertThrows(IllegalArgumentException::class.java) { store.partialSize("../escape.bin") }
    assertThrows(IllegalArgumentException::class.java) { store.deleteFinal("dir/model.bin") }
  }

  private companion object {
    const val SHA256_ABC = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
  }
}
