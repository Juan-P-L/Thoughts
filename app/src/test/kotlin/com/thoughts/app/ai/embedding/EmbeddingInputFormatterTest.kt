package com.thoughts.app.ai.embedding

import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddingInputFormatterTest {

  private val formatter = EmbeddingInputFormatter()

  @Test
  fun aDocumentKeepsItsRoleTitleAndInnerText() {
    val formatted =
      formatter.format(
        EmbeddingInput(
          role = EmbeddingRole.DOCUMENT,
          title = "  Launch plan  ",
          text = "  Two  spaces stay inside.  \n",
        ),
      )

    assertEquals(EmbeddingRole.DOCUMENT, formatted.role)
    assertEquals("Launch plan", formatted.title)
    assertEquals("Two  spaces stay inside.", formatted.text)
  }

  @Test
  fun aQueryDropsTheTitleEvenWhenOneIsSupplied() {
    val formatted =
      formatter.format(
        EmbeddingInput(role = EmbeddingRole.QUERY, title = "Ignored", text = "When is the launch?"),
      )

    assertEquals(EmbeddingRole.QUERY, formatted.role)
    assertNull(formatted.title)
    assertEquals("When is the launch?", formatted.text)
  }

  @Test
  fun aBlankOrMissingTitleBecomesNull() {
    assertNull(
      formatter.format(EmbeddingInput(EmbeddingRole.DOCUMENT, title = null, text = "body")).title,
    )
    assertNull(
      formatter.format(EmbeddingInput(EmbeddingRole.DOCUMENT, title = "   ", text = "body")).title,
    )
  }

  @Test
  fun aLongTitleIsBoundedWithoutSplittingACodePoint() {
    val longTitle = "t".repeat(300)

    val formatted =
      formatter.format(
        EmbeddingInput(EmbeddingRole.DOCUMENT, title = longTitle, text = "short"),
      )

    assertEquals(EmbeddingInputFormatter.TITLE_MAX_CODE_POINTS, formatted.title!!.length)
    assertEquals(longTitle.take(EmbeddingInputFormatter.TITLE_MAX_CODE_POINTS), formatted.title)
  }

  @Test
  fun anInBudgetInputIsPassedThroughUnchanged() {
    val text = "The launch review is on Friday and needs two demos."
    val input = EmbeddingInput(EmbeddingRole.DOCUMENT, title = "Launch", text = text)

    val first = formatter.format(input)
    val second = formatter.format(input)

    assertEquals(input, first)
    assertEquals(first, second)
    assertTrue(formatter.estimatedTokens(first) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
  }

  @Test
  fun anOverBudgetDocumentIsTruncatedAtAWordBoundaryUnderTheBudget() {
    val text = (1..1_200).joinToString(" ") { "word$it" }
    assertTrue(text.length > 1_600)

    val formatted =
      formatter.format(EmbeddingInput(EmbeddingRole.DOCUMENT, title = "Long note", text = text))

    assertTrue(formatted.text.length < text.length)
    assertTrue(formatter.estimatedTokens(formatted) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
    // Every piece of the result is a whole source word, so the cut landed on a boundary.
    assertTrue(formatted.text.split(' ').all { piece -> piece.matches(Regex("word\\d+")) })
    assertFalse(formatted.text.endsWith(" "))
    assertEquals("Long note", formatted.title)
  }

  @Test
  fun anOverBudgetQueryIsAlsoBounded() {
    val text = "question ".repeat(400)

    val formatted = formatter.format(EmbeddingInput(EmbeddingRole.QUERY, text = text))

    assertNull(formatted.title)
    assertTrue(formatter.estimatedTokens(formatted) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
    assertTrue(formatted.text.length < text.length)
  }

  @Test
  fun truncationNeverSplitsASurrogatePair() {
    val text = "😀".repeat(2_000)

    val formatted = formatter.format(EmbeddingInput(EmbeddingRole.DOCUMENT, text = text))

    assertTrue(formatted.text.codePointCount(0, formatted.text.length) < 2_000)
    assertNoLoneSurrogate(formatted.text)
    assertTrue(formatter.estimatedTokens(formatted) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
  }

  @Test
  fun truncationWithEmojiAndSpacesAlsoKeepsPairsWhole() {
    val text = "😀😀😀 ".repeat(400)

    val formatted = formatter.format(EmbeddingInput(EmbeddingRole.DOCUMENT, text = text))

    assertNoLoneSurrogate(formatted.text)
    assertTrue(formatter.estimatedTokens(formatted) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
  }

  @Test
  fun theEstimateRoundsUpAndTheReservesMatchTheRole() {
    assertEquals(1, formatter.estimateTokens("a"))
    assertEquals(1, formatter.estimateTokens("abc"))
    assertEquals(2, formatter.estimateTokens("abcd"))
    assertEquals(0, formatter.estimateTokens(""))

    val query = EmbeddingInput(EmbeddingRole.QUERY, text = "abc")
    val document = EmbeddingInput(EmbeddingRole.DOCUMENT, text = "abc")
    assertEquals(
      1 + EmbeddingInputFormatter.QUERY_TEMPLATE_RESERVE_TOKENS,
      formatter.estimatedTokens(query),
    )
    assertEquals(
      1 + EmbeddingInputFormatter.DOCUMENT_TEMPLATE_RESERVE_TOKENS,
      formatter.estimatedTokens(document),
    )
  }

  @Test
  fun aVeryLongTitleLeavesRoomForTheChunkText() {
    val formatted =
      formatter.format(
        EmbeddingInput(
          role = EmbeddingRole.DOCUMENT,
          title = "Title ".repeat(100),
          text = "body ".repeat(2_000),
        ),
      )

    assertTrue(formatter.estimatedTokens(formatted) <= EmbeddingInputFormatter.MAX_MODEL_TOKENS)
    assertFalse(formatted.text.isBlank())
  }

  private fun assertNoLoneSurrogate(text: String) {
    text.forEachIndexed { index, char ->
      if (Character.isHighSurrogate(char)) {
        assertTrue(
          "A high surrogate at $index is not followed by a low surrogate",
          index + 1 < text.length && Character.isLowSurrogate(text[index + 1]),
        )
      }
      if (Character.isLowSurrogate(char)) {
        assertTrue(
          "A low surrogate at $index is not preceded by a high surrogate",
          index > 0 && Character.isHighSurrogate(text[index - 1]),
        )
      }
    }
  }
}
