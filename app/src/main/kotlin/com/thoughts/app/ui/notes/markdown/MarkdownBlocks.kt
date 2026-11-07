package com.thoughts.app.ui.notes.markdown

/** One renderable block of the deliberately small Markdown subset. */
sealed interface MarkdownBlock {
  data class Heading(val level: Int, val text: String) : MarkdownBlock

  data class Paragraph(val text: String) : MarkdownBlock

  data class ListItem(
    val text: String,
    val ordered: Boolean = false,
    val checked: Boolean? = null,
    val number: Int? = null,
  ) : MarkdownBlock

  data class CodeBlock(val language: String?, val code: String) : MarkdownBlock
}

/** Inline span kinds the preview knows how to style. Nesting is intentionally unsupported. */
enum class InlineStyle {
  PLAIN,
  BOLD,
  ITALIC,
  CODE,
  LINK,
}

data class MarkdownInline(
  val text: String,
  val style: InlineStyle = InlineStyle.PLAIN,
  val href: String? = null,
)
