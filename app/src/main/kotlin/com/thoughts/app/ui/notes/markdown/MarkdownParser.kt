package com.thoughts.app.ui.notes.markdown

/**
 * A minimal, in-house Markdown parser for the editor preview.
 *
 * Supported: ATX headings (`#`..`######`), paragraphs, unordered lists (`- `/`* `), ordered lists
 * (`1. `), checklists (`- [ ]`/`- [x]`), fenced code blocks, bold, italic, inline code and links.
 * Not supported by design: nested lists, tables, images, HTML, strikethrough, block quotes and
 * interactive checkboxes. No third-party Markdown dependency is involved.
 */
object MarkdownParser {

  private val HEADING = Regex("^(#{1,6})\\s+(.*)$")
  private val CHECKLIST = Regex("^\\s*[-*]\\s+\\[([ xX])]\\s+(.*)$")
  private val ORDERED = Regex("^\\s*(\\d+)\\.\\s+(.*)$")
  private val BULLET = Regex("^\\s*[-*]\\s+(.*)$")
  private val FENCE = Regex("^\\s*```(.*)$")

  fun parse(markdown: String): List<MarkdownBlock> {
    if (markdown.isBlank()) return emptyList()

    val blocks = mutableListOf<MarkdownBlock>()
    val paragraph = mutableListOf<String>()
    val lines = markdown.lines()
    var orderedNumber = 0

    fun resetOrdered() {
      orderedNumber = 0
    }

    fun flushParagraph() {
      if (paragraph.isNotEmpty()) {
        blocks += MarkdownBlock.Paragraph(paragraph.joinToString("\n").trimEnd())
        paragraph.clear()
        resetOrdered()
      }
    }

    var index = 0
    while (index < lines.size) {
      val line = lines[index]

      val fence = FENCE.matchEntire(line)
      if (fence != null) {
        flushParagraph()
        resetOrdered()
        val language = fence.groupValues[1].trim().ifBlank { null }
        val code = mutableListOf<String>()
        index++
        while (index < lines.size && !FENCE.matches(lines[index])) {
          code += lines[index]
          index++
        }
        if (index < lines.size) index++ // consume the closing fence
        blocks += MarkdownBlock.CodeBlock(language, code.joinToString("\n"))
        continue
      }

      val heading = HEADING.matchEntire(line)
      if (heading != null) {
        flushParagraph()
        resetOrdered()
        blocks += MarkdownBlock.Heading(
          level = heading.groupValues[1].length,
          text = heading.groupValues[2].trim(),
        )
        index++
        continue
      }

      val checklist = CHECKLIST.matchEntire(line)
      if (checklist != null) {
        flushParagraph()
        resetOrdered()
        blocks += MarkdownBlock.ListItem(
          text = checklist.groupValues[2].trim(),
          checked = checklist.groupValues[1].equals("x", ignoreCase = true),
        )
        index++
        continue
      }

      val ordered = ORDERED.matchEntire(line)
      if (ordered != null) {
        flushParagraph()
        orderedNumber++
        blocks += MarkdownBlock.ListItem(
          text = ordered.groupValues[2].trim(),
          ordered = true,
          number = orderedNumber,
        )
        index++
        continue
      }

      val bullet = BULLET.matchEntire(line)
      if (bullet != null) {
        flushParagraph()
        resetOrdered()
        blocks += MarkdownBlock.ListItem(text = bullet.groupValues[1].trim())
        index++
        continue
      }

      if (line.isBlank()) {
        flushParagraph()
        resetOrdered()
        index++
        continue
      }

      paragraph += line
      index++
    }

    flushParagraph()
    return blocks
  }

  fun parseInline(text: String): List<MarkdownInline> {
    val result = mutableListOf<MarkdownInline>()
    val plain = StringBuilder()

    fun flushPlain() {
      if (plain.isNotEmpty()) {
        result += MarkdownInline(plain.toString())
        plain.clear()
      }
    }

    var index = 0
    while (index < text.length) {
      val char = text[index]

      if (char == '\\' && index + 1 < text.length) {
        plain.append(text[index + 1])
        index += 2
        continue
      }

      if (char == '`') {
        val closing = text.indexOf('`', index + 1)
        if (closing > index) {
          flushPlain()
          result += MarkdownInline(text.substring(index + 1, closing), InlineStyle.CODE)
          index = closing + 1
          continue
        }
      }

      if (char == '*' || char == '_') {
        val marker = if (text.startsWith("$char$char", index)) "$char$char" else "$char"
        val contentStart = index + marker.length
        val closing = text.indexOf(marker, contentStart)
        if (closing > contentStart) {
          flushPlain()
          result += MarkdownInline(
            text = text.substring(contentStart, closing),
            style = if (marker.length == 2) InlineStyle.BOLD else InlineStyle.ITALIC,
          )
          index = closing + marker.length
          continue
        }
      }

      if (char == '[') {
        val closeBracket = text.indexOf(']', index + 1)
        if (closeBracket > index && closeBracket + 1 < text.length && text[closeBracket + 1] == '(') {
          val closeParen = text.indexOf(')', closeBracket + 2)
          if (closeParen > closeBracket) {
            flushPlain()
            result += MarkdownInline(
              text = text.substring(index + 1, closeBracket),
              style = InlineStyle.LINK,
              href = text.substring(closeBracket + 2, closeParen),
            )
            index = closeParen + 1
            continue
          }
        }
      }

      plain.append(char)
      index++
    }

    flushPlain()
    return result
  }
}
