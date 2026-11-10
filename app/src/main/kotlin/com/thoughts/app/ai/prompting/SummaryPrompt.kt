package com.thoughts.app.ai.prompting

import kotlin.math.ceil

/** One note (or note segment) rendered into a summary prompt. */
data class PromptNote(val title: String, val bodyMarkdown: String)

/**
 * Deterministic, versioned prompts and a conservative token budget for the summarize action.
 *
 * The estimator is character based (`ceil(chars / 4)`) with a small per-note overhead. It is
 * intentionally pessimistic: the 2,048-token context is split into a 512-token output reserve, a
 * 200-token prompt reserve, and the remaining single-pass input budget. Long selections are packed
 * into whole-note map groups of at most 1,100 input tokens with a 160-token partial-summary budget.
 *
 * This object is pure Kotlin so the budget and prompt shapes are covered by JVM tests without a
 * model or a device.
 */
object SummaryPrompt {
  /** Version stamped on AI jobs/results; bump when a template or the budget changes. */
  const val TEMPLATE_VERSION: String = "summary-v1"

  const val CONTEXT_TOKENS: Int = 2_048
  const val OUTPUT_RESERVE_TOKENS: Int = 512
  const val PROMPT_RESERVE_TOKENS: Int = 200
  const val MAP_INPUT_TOKENS: Int = 1_100
  const val MAP_OUTPUT_TOKENS: Int = 160

  /** Approximate tokens added by a numbered note heading and separators. */
  const val NOTE_OVERHEAD_TOKENS: Int = 12

  /** Maximum recursion depth when partial summaries are still too large to synthesize directly. */
  const val MAX_MAP_LEVELS: Int = 3

  /** Input budget of a single streaming pass: 2,048 - 512 - 200. */
  val SINGLE_PASS_INPUT_TOKENS: Int =
    CONTEXT_TOKENS - OUTPUT_RESERVE_TOKENS - PROMPT_RESERVE_TOKENS

  /** Conservative character count for a token budget. */
  fun maxCharsForTokens(tokens: Int): Int = tokens * 4

  /** Conservative token estimate for one string. Blank text costs nothing. */
  fun estimateTokens(text: String): Int = if (text.isBlank()) 0 else ceil(text.length / 4.0).toInt()

  /** Estimated input cost of one note, including its heading overhead. */
  fun estimateNoteTokens(note: PromptNote): Int =
    NOTE_OVERHEAD_TOKENS + estimateTokens(note.title) + estimateTokens(note.bodyMarkdown)

  fun estimateNotesTokens(notes: List<PromptNote>): Int = notes.sumOf(::estimateNoteTokens)

  /** True when all notes fit one streaming pass with the output reserve intact. */
  fun fitsSinglePass(notes: List<PromptNote>): Boolean =
    estimateNotesTokens(notes) <= SINGLE_PASS_INPUT_TOKENS

  /**
   * The fixed system instruction. The reply language is the only variable; the rubric forbids
   * inventing facts or using outside knowledge.
   */
  fun systemInstruction(language: String): String =
    "You summarize user notes. Use only the supplied notes. Do not invent facts. " +
      "Reply in $language. Return Markdown with no preamble."

  /** One streaming prompt that covers the whole selection. */
  fun singlePassPrompt(notes: List<PromptNote>, language: String): String =
    buildString {
      append("Summarize these notes in ").append(language).append(".\n\n")
      append(renderNotes(notes))
      append(
        "\n\nWrite a Markdown summary: a short title line, then key points. " +
          "Use only the notes above and write no preamble.",
      )
    }

  /** Non-streamed prompt for one map group of whole notes or note segments. */
  fun mapPrompt(notes: List<PromptNote>, language: String): String =
    buildString {
      append("Summarize this part of a larger note set in ").append(language).append(".\n\n")
      append(renderNotes(notes))
      append(
        "\n\nReturn 3 to 6 Markdown bullet points. Keep names, numbers and decisions. " +
          "Use only the notes above and write no preamble.",
      )
    }

  /** Non-streamed prompt for a reduce level; returns a compact combined outline. */
  fun reducePrompt(partialSummaries: List<String>, language: String): String =
    buildString {
      append("Combine these partial summaries into one outline in ").append(language).append(".\n\n")
      append(renderSummaries(partialSummaries))
      append("\n\nReturn Markdown bullet points only. Remove repetition and write no preamble.")
    }

  /** The final streaming pass over map/reduce summaries. */
  fun synthesisPrompt(partialSummaries: List<String>, language: String): String =
    buildString {
      append("Write one final summary in ").append(language).append(" from these partial summaries.\n\n")
      append(renderSummaries(partialSummaries))
      append(
        "\n\nReturn Markdown: a short title line, then key points. " +
          "Keep the important facts and write no preamble.",
      )
    }

  /**
   * Splits an oversized body into paragraph, then sentence, then hard-cut segments that each fit
   * [maxTokens]. Blank segments are dropped; the result is never empty for a non-blank body.
   */
  fun segmentBody(bodyMarkdown: String, maxTokens: Int = MAP_INPUT_TOKENS): List<String> {
    val trimmed = bodyMarkdown.trim()
    if (trimmed.isEmpty()) return emptyList()
    val maxChars = maxCharsForTokens(maxTokens).coerceAtLeast(1)
    if (trimmed.length <= maxChars) return listOf(trimmed)

    val segments = mutableListOf<String>()
    val current = StringBuilder()
    fun flush() {
      if (current.isNotBlank()) segments.add(current.toString().trim())
      current.clear()
    }
    fun appendUnit(unit: String) {
      if (current.length + unit.length + 1 <= maxChars) {
        if (current.isNotEmpty()) current.append('\n')
        current.append(unit)
        return
      }
      flush()
      if (unit.length <= maxChars) {
        current.append(unit)
        return
      }
      // A single paragraph or sentence is still too large: hard-cut it.
      var start = 0
      while (start < unit.length) {
        val end = (start + maxChars).coerceAtMost(unit.length)
        val piece = unit.substring(start, end).trim()
        if (piece.isNotEmpty()) segments.add(piece)
        start = end
      }
    }

    val paragraphs = trimmed.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }
    for (paragraph in paragraphs) {
      if (paragraph.length <= maxChars) {
        appendUnit(paragraph)
      } else {
        val sentences = splitSentences(paragraph)
        sentences.forEach(::appendUnit)
      }
    }
    flush()
    return segments
  }

  private fun splitSentences(text: String): List<String> {
    val result = mutableListOf<String>()
    val builder = StringBuilder()
    var index = 0
    while (index < text.length) {
      val char = text[index]
      builder.append(char)
      val isBoundary =
        (char == '.' || char == '!' || char == '?' || char == '\n') &&
          (index == text.length - 1 || text[index + 1].isWhitespace())
      if (isBoundary) {
        val sentence = builder.toString().trim()
        if (sentence.isNotEmpty()) result.add(sentence)
        builder.clear()
      }
      index++
    }
    val tail = builder.toString().trim()
    if (tail.isNotEmpty()) result.add(tail)
    return result.ifEmpty { listOf(text) }
  }

  private fun renderNotes(notes: List<PromptNote>): String =
    notes.mapIndexed { index, note ->
      "Note ${index + 1}: ${note.title.trim()}\n${note.bodyMarkdown.trim()}"
    }.joinToString("\n\n")

  private fun renderSummaries(partialSummaries: List<String>): String =
    partialSummaries.mapIndexed { index, summary ->
      "Part ${index + 1}:\n${summary.trim()}"
    }.joinToString("\n\n")
}
