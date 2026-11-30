package com.thoughts.app.ai.indexing

import com.thoughts.app.domain.model.Chunk
import com.thoughts.app.domain.model.CURRENT_CHUNK_VERSION
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Splits note Markdown into deterministic, overlapping retrieval chunks.
 *
 * The chunker is pure Kotlin: it never reads the database, a model, or the clock. It works on the
 * original body string and only uses whitespace-delimited word spans, so every chunk satisfies
 * `bodyMarkdown.substring(chunk.startOffset, chunk.endOffset) == chunk.text` and the SHA-256 hash is
 * reproducible. Markdown syntax is intentionally kept; normalizing it would move the offsets.
 *
 * Rules:
 * - A paragraph ends at a blank or whitespace-only line. Paragraphs over [MAX_CHUNK_WORDS] words
 *   split after `.`/`!`/`?` followed by whitespace or at a line break; an oversized sentence splits
 *   at the word boundary before the cap.
 * - Chunks pack whole paragraph/sentence units greedily up to [MAX_CHUNK_WORDS]; chunks end on a
 *   unit boundary whenever one fits, otherwise on a word boundary at the cap.
 * - Adjacent chunks overlap by about [TARGET_OVERLAP_PERCENT]% of the previous chunk's words,
 *   preferring a unit boundary inside that tail and falling back to a word boundary.
 */
class NoteChunker {

  /** Returns chunks ordered by [Chunk.ordinal] starting at 0; a blank body produces no chunks. */
  fun chunk(noteId: Long, bodyMarkdown: String): List<Chunk> {
    val words = WORD.findAll(bodyMarkdown).map { it.range }.toList()
    if (words.isEmpty()) return emptyList()

    val unitEnds = buildUnitEnds(bodyMarkdown, words)
    val unitStarts = buildSet {
      add(0)
      unitEnds.dropLast(1).forEach(::add)
    }

    val chunks = ArrayList<Chunk>()
    var startWord = 0
    var ordinal = 0
    while (startWord < words.size) {
      val limit = minOf(words.size, startWord + MAX_CHUNK_WORDS)
      val endWord =
        if (startWord in unitStarts) {
          largestBoundaryAtMost(unitEnds, limit).takeIf { it > startWord } ?: limit
        } else {
          // The overlap started inside a unit. Extending only to that unit's own end could produce
          // a tiny chunk, so prefer a boundary that actually reaches the target size, else use the
          // word cap. Only a short final chunk may fall below MIN_CHUNK_WORDS.
          largestBoundaryAtMost(unitEnds, limit).takeIf { it >= startWord + MIN_CHUNK_WORDS }
            ?: limit
        }

      val startOffset = words[startWord].first
      val endOffset = words[endWord - 1].last + 1
      // Word spans start and end on non-whitespace characters, so the chunk is already trimmed and
      // substring(startOffset, endOffset) is exactly text.
      val text = bodyMarkdown.substring(startOffset, endOffset)
      chunks.add(
        Chunk(
          noteId = noteId,
          ordinal = ordinal++,
          text = text,
          startOffset = startOffset,
          endOffset = endOffset,
          contentHash = sha256(text),
          indexVersion = CHUNKER_VERSION,
        ),
      )

      if (endWord >= words.size) break
      startWord = nextStart(unitStarts, startWord, endWord)
    }
    return chunks
  }

  /**
   * Unit end offsets, exclusive, in ascending order. Units tile the whole word sequence, so no word
   * falls between two chunks.
   */
  private fun buildUnitEnds(bodyMarkdown: String, words: List<IntRange>): List<Int> {
    val paragraphEnds = ArrayList<Int>()
    for (index in 0 until words.size - 1) {
      val gap = bodyMarkdown.substring(words[index].last + 1, words[index + 1].first)
      if (BLANK_LINE.containsMatchIn(gap)) paragraphEnds.add(index + 1)
    }
    paragraphEnds.add(words.size)

    val unitEnds = mutableListOf<Int>()
    var paragraphStart = 0
    for (paragraphEnd in paragraphEnds) {
      if (paragraphEnd - paragraphStart <= MAX_CHUNK_WORDS) {
        unitEnds.add(paragraphEnd)
      } else {
        var unitStart = paragraphStart
        for (word in paragraphStart until paragraphEnd) {
          val atParagraphEnd = word == paragraphEnd - 1
          val gapHasNewline =
            !atParagraphEnd &&
              bodyMarkdown
                .substring(words[word].last + 1, words[word + 1].first)
                .contains('\n')
          if (atParagraphEnd || gapHasNewline || endsSentence(bodyMarkdown, words[word])) {
            appendCappedUnits(unitEnds, unitStart, word + 1)
            unitStart = word + 1
          }
        }
      }
      paragraphStart = paragraphEnd
    }
    return unitEnds
  }

  /** Adds [start, endExclusive) as units of at most [MAX_CHUNK_WORDS] words each. */
  private fun appendCappedUnits(unitEnds: MutableList<Int>, start: Int, endExclusive: Int) {
    var boundary = start + MAX_CHUNK_WORDS
    while (boundary < endExclusive) {
      unitEnds.add(boundary)
      boundary += MAX_CHUNK_WORDS
    }
    unitEnds.add(endExclusive)
  }

  private fun endsSentence(bodyMarkdown: String, word: IntRange): Boolean =
    bodyMarkdown[word.last] in SENTENCE_END_CHARS

  /**
   * The next chunk starts inside the previous chunk's tail, at a unit boundary near 15% of its words
   * when one exists, otherwise at the matching word boundary. The start always advances, so passes
   * terminate even for one-word chunks.
   */
  private fun nextStart(unitStarts: Set<Int>, startWord: Int, endWord: Int): Int {
    val previousWords = endWord - startWord
    if (previousWords <= 1) return endWord

    val overlapWords = maxOf(1, (previousWords * TARGET_OVERLAP_PERCENT / 100.0).roundToInt())
    val target = endWord - overlapWords
    val tolerance = maxOf(1, (previousWords * OVERLAP_TOLERANCE_PERCENT / 100.0).roundToInt())
    val low = maxOf(startWord + 1, target - tolerance)
    val high = minOf(endWord - 1, target + tolerance)
    val candidate = unitStarts.filter { it in low..high }.minByOrNull { abs(it - target) }
    return candidate ?: target.coerceIn(startWord + 1, endWord - 1)
  }

  private fun largestBoundaryAtMost(boundaries: List<Int>, limit: Int): Int {
    var low = 0
    var high = boundaries.size - 1
    var result = 0
    while (low <= high) {
      val mid = (low + high) ushr 1
      if (boundaries[mid] <= limit) {
        result = boundaries[mid]
        low = mid + 1
      } else {
        high = mid - 1
      }
    }
    return result
  }

  private fun sha256(text: String): String {
    val digest = MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
    val hex = StringBuilder(digest.size * 2)
    digest.forEach { byte ->
      val value = byte.toInt() and 0xff
      hex.append(HEX[value ushr 4]).append(HEX[value and 0x0f])
    }
    return hex.toString()
  }

  companion object {
    /** Written to [Chunk.indexVersion] and `IndexManifest.chunkingVersion`. */
    const val CHUNKER_VERSION = CURRENT_CHUNK_VERSION

    const val MAX_CHUNK_WORDS = 250
    const val MIN_CHUNK_WORDS = 150
    const val TARGET_OVERLAP_PERCENT = 15

    private const val OVERLAP_TOLERANCE_PERCENT = 5
    private const val HEX = "0123456789abcdef"
    private val WORD = Regex("\\S+")
    private val BLANK_LINE = Regex("\\r?\\n[ \\t]*\\r?\\n")
    private val SENTENCE_END_CHARS = charArrayOf('.', '!', '?')
  }
}
