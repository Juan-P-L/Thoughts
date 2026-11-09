package com.thoughts.app.ai.indexing

import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteChunkerTest {

  private val chunker = NoteChunker()

  @Test
  fun blankAndWhitespaceBodiesProduceNoChunks() {
    assertTrue(chunker.chunk(1, "").isEmpty())
    assertTrue(chunker.chunk(1, "  \n\t\n  ").isEmpty())
  }

  @Test
  fun chunkTextMatchesTheOffsetsAndHashForAParagraphNote() {
    val body = "${words(40)}\n\n${words(30)}\n\n${words(20)}"
    val chunks = chunker.chunk(noteId = 7, bodyMarkdown = body)

    assertEquals(1, chunks.size)
    val chunk = chunks.single()
    assertEquals(body.substring(chunk.startOffset, chunk.endOffset), chunk.text)
    assertEquals(90, wordCount(chunk.text))
    assertEquals(sha256(chunk.text), chunk.contentHash)
    assertEquals(0, chunk.startOffset)
  }

  @Test
  fun chunksAreOrderedAndCarryTheChunkerVersion() {
    val body = (1..4).joinToString(" ") { sentence(80) }
    val chunks = chunker.chunk(noteId = 3, bodyMarkdown = body)

    assertTrue(chunks.size > 1)
    assertEquals(chunks.indices.toList(), chunks.map { it.ordinal })
    assertTrue(chunks.all { it.indexVersion == NoteChunker.CHUNKER_VERSION })
    assertTrue(chunks.all { body.substring(it.startOffset, it.endOffset) == it.text })
  }

  @Test
  fun longParagraphsCloseOnSentenceBoundaries() {
    val body = (1..5).joinToString(" ") { sentence(60) }
    val chunks = chunker.chunk(noteId = 1, bodyMarkdown = body)

    assertTrue(chunks.size > 1)
    assertTrue(chunks.take(chunks.size - 1).all { it.text.endsWith(".") })
    assertTrue(chunks.all { wordCount(it.text) <= NoteChunker.MAX_CHUNK_WORDS })
  }

  @Test
  fun adjacentChunksOverlapByAboutFifteenPercent() {
    val body = (1..20).joinToString(" ") { sentence(60) }
    val chunks = chunker.chunk(noteId = 1, bodyMarkdown = body)

    assertTrue(chunks.size >= 3)
    chunks.zipWithNext().forEach { (previous, next) ->
      assertTrue("Chunks must overlap", next.startOffset < previous.endOffset)
      assertNotEquals(previous.startOffset, next.startOffset)
      val overlapText = body.substring(next.startOffset, previous.endOffset)
      val ratio = wordCount(overlapText).toDouble() / wordCount(previous.text)
      assertTrue("Overlap $ratio outside 10-20%", ratio in 0.10..0.20)
    }
  }

  @Test
  fun anOversizedSentenceSplitsAtTheWordCap() {
    val body = words(600)
    val chunks = chunker.chunk(noteId = 1, bodyMarkdown = body)

    assertTrue(chunks.size >= 3)
    assertTrue(chunks.all { wordCount(it.text) <= NoteChunker.MAX_CHUNK_WORDS })
    assertEquals(NoteChunker.MAX_CHUNK_WORDS, wordCount(chunks.first().text))
    assertEquals(chunks.indices.toList(), chunks.map { it.ordinal })
  }

  @Test
  fun aNoWhitespaceBodyStaysOneChunk() {
    val body = "a".repeat(1_000)
    val chunks = chunker.chunk(noteId = 1, bodyMarkdown = body)

    assertEquals(1, chunks.size)
    assertEquals(body, chunks.single().text)
    assertEquals(0, chunks.single().startOffset)
    assertEquals(body.length, chunks.single().endOffset)
  }

  @Test
  fun chunkingIsDeterministic() {
    val body = "${sentence(180)}\n\n${words(120)}\n\n${sentence(320)}"

    assertEquals(chunker.chunk(9, body), chunker.chunk(9, body))
  }

  @Test
  fun contentHashesAreLowercaseSha256OfTheChunkText() {
    val chunks = chunker.chunk(noteId = 1, bodyMarkdown = "${words(30)}\n\n${words(280)}")

    assertTrue(chunks.isNotEmpty())
    chunks.forEach { chunk ->
      assertEquals(64, chunk.contentHash.length)
      assertEquals(chunk.contentHash.lowercase(), chunk.contentHash)
      assertEquals(sha256(chunk.text), chunk.contentHash)
    }
  }

  private fun words(count: Int, prefix: String = "word"): String =
    (1..count).joinToString(" ") { "$prefix$it" }

  private fun sentence(count: Int): String = words(count) + "."

  private fun wordCount(text: String): Int =
    text.split(WHITESPACE).count { it.isNotEmpty() }

  private fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256")
      .digest(text.toByteArray(Charsets.UTF_8))
      .joinToString("") { byte -> "%02x".format(byte.toInt() and 0xff) }

  companion object {
    private val WHITESPACE = Regex("\\s+")
  }
}
