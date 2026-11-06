package com.thoughts.app.data

import com.thoughts.app.data.objectbox.entity.EmbeddingEntity
import com.thoughts.app.data.objectbox.mapper.toDomain
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class ChunkEmbeddingRepositoryTest : ObjectBoxTestBase() {

  @Test
  fun chunksSurviveAReopenInOrdinalOrder() = runTest {
    val note = noteRepository().create(note())
    chunkRepository().replaceForNote(
      note.id,
      listOf(
        chunk(note.id, ordinal = 1, text = "second"),
        chunk(note.id, ordinal = 0, text = "first"),
      ),
    )

    reopenStore()

    val chunks = chunkRepository().getForNote(note.id)
    assertEquals(listOf(0, 1), chunks.map { it.ordinal })
    assertEquals(listOf("first", "second"), chunks.map { it.text })
    assertEquals(10, chunks[1].startOffset)
    assertEquals("hash-1", chunks[1].contentHash)
  }

  @Test
  fun a768FloatVectorRoundTripsThroughAReopen() = runTest {
    val note = noteRepository().create(note())
    val chunk = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id))).single()
    val expected = FloatArray(768) { index -> (index % 17).toFloat() / 10f }

    val stored = embeddingRepository().put(embedding(chunk.id, vector = expected))
    assertArrayEquals(expected, stored.vector, 0.0f)

    reopenStore()

    val reloaded = embeddingRepository().getByChunkAndModel(chunk.id, "embeddinggemma-300m")
    assertNotNull(reloaded)
    assertArrayEquals(expected, reloaded!!.vector, 0.0f)
    assertEquals(768, reloaded.dimensions)
  }

  @Test
  fun invalidEmbeddingsAreRejectedBeforeTheyReachTheBox() = runTest {
    val note = noteRepository().create(note())
    val chunk = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id))).single()

    val wrongLength = runCatching {
      embeddingRepository().put(embedding(chunk.id, vector = FloatArray(3)))
    }.exceptionOrNull()
    val wrongDimensions = runCatching {
      embeddingRepository().put(embedding(chunk.id, dimensions = 512, vector = FloatArray(512)))
    }.exceptionOrNull()

    assertTrue(wrongLength is IllegalArgumentException)
    assertTrue(wrongDimensions is IllegalArgumentException)
    assertNull(embeddingRepository().getByChunkAndModel(chunk.id, "embeddinggemma-300m"))

    assertThrows(IllegalArgumentException::class.java) {
      EmbeddingEntity(chunkId = chunk.id, modelId = "embeddinggemma-300m", vector = null).toDomain()
    }
  }

  @Test
  fun replacingChunksDropsTheirEmbeddings() = runTest {
    val note = noteRepository().create(note())
    val oldChunk = chunkRepository().replaceForNote(note.id, listOf(chunk(note.id))).single()
    embeddingRepository().put(embedding(oldChunk.id))

    chunkRepository().replaceForNote(
      note.id,
      listOf(chunk(note.id, ordinal = 0, text = "replacement")),
    )

    assertEquals("replacement", chunkRepository().getForNote(note.id).single().text)
    assertNull(embeddingRepository().getByChunkAndModel(oldChunk.id, "embeddinggemma-300m"))
  }
}
