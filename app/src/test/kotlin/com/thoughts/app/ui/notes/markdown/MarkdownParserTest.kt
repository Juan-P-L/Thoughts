package com.thoughts.app.ui.notes.markdown

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownParserTest {

  @Test
  fun parsesAtxHeadings() {
    val blocks = MarkdownParser.parse("# One\n### Three\n###### Six")

    assertEquals(
      listOf(
        MarkdownBlock.Heading(1, "One"),
        MarkdownBlock.Heading(3, "Three"),
        MarkdownBlock.Heading(6, "Six"),
      ),
      blocks,
    )
  }

  @Test
  fun joinsConsecutivePlainLinesIntoOneParagraph() {
    val blocks = MarkdownParser.parse("First line\nsecond line\n\nNew paragraph")

    assertEquals(
      listOf(
        MarkdownBlock.Paragraph("First line\nsecond line"),
        MarkdownBlock.Paragraph("New paragraph"),
      ),
      blocks,
    )
  }

  @Test
  fun parsesBulletsOrderedItemsAndChecklists() {
    val blocks =
      MarkdownParser.parse(
        """
        - Milk
        * Eggs
        1. First
        2. Second
        - [ ] Todo
        - [x] Done
        """.trimIndent(),
      )

    assertEquals(
      listOf(
        MarkdownBlock.ListItem("Milk"),
        MarkdownBlock.ListItem("Eggs"),
        MarkdownBlock.ListItem("First", ordered = true, number = 1),
        MarkdownBlock.ListItem("Second", ordered = true, number = 2),
        MarkdownBlock.ListItem("Todo", checked = false),
        MarkdownBlock.ListItem("Done", checked = true),
      ),
      blocks,
    )
  }

  @Test
  fun parsesFencedCodeBlocksWithALanguage() {
    val blocks = MarkdownParser.parse("Before\n\n```kotlin\nval x = 1\nval y = 2\n```\n\nAfter")

    assertEquals(
      listOf(
        MarkdownBlock.Paragraph("Before"),
        MarkdownBlock.CodeBlock("kotlin", "val x = 1\nval y = 2"),
        MarkdownBlock.Paragraph("After"),
      ),
      blocks,
    )
  }

  @Test
  fun blankMarkdownHasNoBlocks() {
    assertTrue(MarkdownParser.parse("   \n\n ").isEmpty())
  }

  @Test
  fun parsesInlineBoldItalicCodeAndLinks() {
    val tokens = MarkdownParser.parseInline("A **bold** *italic* `code` and [link](https://example.com)")

    assertEquals(
      listOf(
        MarkdownInline("A "),
        MarkdownInline("bold", InlineStyle.BOLD),
        MarkdownInline(" "),
        MarkdownInline("italic", InlineStyle.ITALIC),
        MarkdownInline(" "),
        MarkdownInline("code", InlineStyle.CODE),
        MarkdownInline(" and "),
        MarkdownInline("link", InlineStyle.LINK, href = "https://example.com"),
      ),
      tokens,
    )
  }

  @Test
  fun underscoreMarkersWorkLikeAsterisks() {
    val tokens = MarkdownParser.parseInline("__bold__ and _italic_")

    assertEquals(
      listOf(
        MarkdownInline("bold", InlineStyle.BOLD),
        MarkdownInline(" and "),
        MarkdownInline("italic", InlineStyle.ITALIC),
      ),
      tokens,
    )
  }

  @Test
  fun unmatchedMarkersStayLiteral() {
    val tokens = MarkdownParser.parseInline("2 * 3 and [not a link]")

    assertEquals(listOf(MarkdownInline("2 * 3 and [not a link]")), tokens)
  }
}
