package com.thoughts.app.ui.notes.markdown

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/** Formatting actions available in the editor toolbar. Headings and code are typed directly. */
enum class MarkdownFormat {
  BOLD,
  ITALIC,
  BULLET,
  CHECKLIST,
  LINK,
}

/**
 * Inserts Markdown around the current selection or at the current line. The body stays a plain
 * Markdown string; the editor never switches to a rich-text model.
 */
object MarkdownEditing {

  fun apply(value: TextFieldValue, format: MarkdownFormat): TextFieldValue =
    when (format) {
      MarkdownFormat.BOLD -> wrap(value, "**")
      MarkdownFormat.ITALIC -> wrap(value, "*")
      MarkdownFormat.LINK -> link(value)
      MarkdownFormat.BULLET -> prefixSelectedLines(value, "- ")
      MarkdownFormat.CHECKLIST -> prefixSelectedLines(value, "- [ ] ")
    }

  private fun wrap(value: TextFieldValue, marker: String): TextFieldValue {
    val text = value.text
    val start = value.selection.min
    val end = value.selection.max
    val newText = text.substring(0, start) + marker + text.substring(start, end) + marker + text.substring(end)
    val selection =
      if (start == end) {
        TextRange(start + marker.length)
      } else {
        TextRange(start + marker.length, end + marker.length)
      }
    return value.copy(text = newText, selection = selection)
  }

  private fun link(value: TextFieldValue): TextFieldValue {
    val text = value.text
    val start = value.selection.min
    val end = value.selection.max
    if (start == end) {
      val inserted = "[](url)"
      val newText = text.substring(0, start) + inserted + text.substring(end)
      // Select the placeholder so typing immediately replaces it.
      return value.copy(text = newText, selection = TextRange(start + 3, start + 6))
    }

    val selected = text.substring(start, end)
    val inserted = "[$selected](url)"
    val newText = text.substring(0, start) + inserted + text.substring(end)
    val urlStart = start + selected.length + 3
    return value.copy(text = newText, selection = TextRange(urlStart, urlStart + 3))
  }

  private fun prefixSelectedLines(value: TextFieldValue, prefix: String): TextFieldValue {
    val text = value.text
    val start = value.selection.min
    val end = value.selection.max
    val firstLineStart = text.lineStartOf(start)
    val lastLineEnd = text.indexOf('\n', end).let { if (it < 0) text.length else it }

    val block = text.substring(firstLineStart, lastLineEnd)
    val lineCount = block.count { it == '\n' } + 1
    val prefixed = block.split("\n").joinToString("\n") { prefix + it }
    val newText = text.substring(0, firstLineStart) + prefixed + text.substring(lastLineEnd)

    return value.copy(
      text = newText,
      selection = TextRange(start + prefix.length, end + prefix.length * lineCount),
    )
  }

  private fun String.lineStartOf(offset: Int): Int {
    if (offset <= 0) return 0
    val newline = lastIndexOf('\n', offset - 1)
    return if (newline < 0) 0 else newline + 1
  }
}
