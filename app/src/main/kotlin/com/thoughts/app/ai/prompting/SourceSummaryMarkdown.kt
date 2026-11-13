package com.thoughts.app.ai.prompting

/** App-owned source identity; original titles remain untouched in persisted provenance. */
object SourceSummaryMarkdown {
  const val DISPLAY_TITLE_CHARS = 160

  fun displayTitle(title: String, language: String): String =
    title.replace(Regex("\\s+"), " ").trim().ifBlank {
      if (language.startsWith("es")) "Nota sin título" else "Untitled note"
    }.take(DISPLAY_TITLE_CHARS)

  fun heading(ordinal: Int, title: String, language: String): String {
    val escaped = buildString {
      for (char in displayTitle(title, language)) {
        if (char in "\\\u0060*_{}[]()#+-.!|><~") append('\\')
        append(char)
      }
    }
    return "## " + ordinal + ". " + escaped
  }
}

/**
 * Incremental body normalization. At most seven leading hashes or one dash are held for
 * classification; ordinary no-newline prose streams as each model delta arrives.
 * Leading/trailing line whitespace is removed; interior blank lines remain.
 * In multi-source bodies, model headings become level three and fence/HTML/setext syntax
 * is escaped so output cannot hide or impersonate the next app-owned source section.
 */
internal class SummaryBodyStream(
  private val prefix: String,
  private val sectioned: Boolean,
  private val emit: suspend (String) -> Unit,
) {
  private enum class Line { START, HASHES, DASH, DASH_SPACE, HEADING_SPACE, PROSE }
  private var state = Line.START
  private var hashes = 0
  private var carriageReturn = false
  private var hasText = false
  private var pendingBreaks = 0
  private val pendingSpaces = StringBuilder()
  private val output = StringBuilder()

  suspend fun push(delta: String) {
    for (char in delta) {
      if (char == '\n' && carriageReturn) {
        carriageReturn = false
        continue
      }
      carriageReturn = char == '\r'
      if (char == '\n' || char == '\r') {
        finishPrefix()
        pendingSpaces.clear()
        if (hasText) pendingBreaks++
        state = Line.START
        hashes = 0
        continue
      }
      when (state) {
        Line.START -> when {
          char.isWhitespace() -> Unit
          sectioned && char == '#' -> { state = Line.HASHES; hashes = 1 }
          sectioned && char == '-' -> state = Line.DASH
          sectioned && char == '=' -> { text("\\="); state = Line.PROSE }
          else -> { character(char); state = Line.PROSE }
        }
        Line.HASHES -> when {
          char == '#' && hashes < 6 -> hashes++
          char.isWhitespace() -> {
            text("###")
            pendingSpaces.append(' ')
            state = Line.HEADING_SPACE
          }
          else -> {
            text("#".repeat(hashes))
            character(char)
            state = Line.PROSE
          }
        }
        Line.DASH -> when {
          char.isWhitespace() -> state = Line.DASH_SPACE
          char == '-' -> { text("\\--"); state = Line.PROSE }
          else -> { text("-"); character(char); state = Line.PROSE }
        }
        Line.DASH_SPACE -> if (!char.isWhitespace()) {
          text("-")
          pendingSpaces.append(' ')
          character(char)
          state = Line.PROSE
        }
        Line.HEADING_SPACE -> if (!char.isWhitespace()) {
          character(char)
          state = Line.PROSE
        }
        Line.PROSE -> if (char.isWhitespace()) pendingSpaces.append(char) else character(char)
      }
    }
    flush()
  }

  suspend fun finish() {
    finishPrefix()
    flush()
    check(hasText) { "The model returned an empty result" }
  }

  private fun finishPrefix() {
    when (state) {
      Line.HASHES -> text("###")
      Line.DASH, Line.DASH_SPACE -> text("\\-")
      else -> Unit
    }
  }

  private fun character(char: Char) {
    val value = when {
      !sectioned -> char.toString()
      char == '<' -> "&lt;"
      char == '\u0060' || char == '~' -> "\\" + char
      else -> char.toString()
    }
    text(value)
  }

  private fun text(value: String) {
    if (!hasText) {
      output.append(prefix)
      hasText = true
    } else if (pendingBreaks > 0) {
      output.append("\n".repeat(pendingBreaks))
      pendingBreaks = 0
    }
    output.append(pendingSpaces)
    pendingSpaces.clear()
    output.append(value)
  }

  private suspend fun flush() {
    if (output.isEmpty()) return
    emit(output.toString())
    output.clear()
  }
}
