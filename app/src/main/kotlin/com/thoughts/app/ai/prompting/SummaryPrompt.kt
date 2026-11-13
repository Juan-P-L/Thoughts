package com.thoughts.app.ai.prompting

import kotlin.math.ceil

/** Exactly one source note, or a segment of it, rendered into a model request. */
data class PromptNote(val title: String, val bodyMarkdown: String)

/** Versioned per-source prompts and conservative character-based token budgets. */
object SummaryPrompt {
  const val TEMPLATE_VERSION: String = "summary-v2"
  const val CONTEXT_TOKENS: Int = 2_048
  const val OUTPUT_RESERVE_TOKENS: Int = 512
  const val PROMPT_RESERVE_TOKENS: Int = 200
  const val MAP_INPUT_TOKENS: Int = 1_100
  const val MAP_OUTPUT_TOKENS: Int = 160
  const val NOTE_OVERHEAD_TOKENS: Int = 12
  const val MAX_MAP_LEVELS: Int = 3
  const val PROMPT_TITLE_CHARS: Int = 128
  val SINGLE_PASS_INPUT_TOKENS: Int =
    CONTEXT_TOKENS - OUTPUT_RESERVE_TOKENS - PROMPT_RESERVE_TOKENS

  fun maxCharsForTokens(tokens: Int): Int = tokens * 4
  fun estimateTokens(text: String): Int = if (text.isBlank()) 0 else ceil(text.length / 4.0).toInt()
  fun estimateNoteTokens(note: PromptNote): Int =
    NOTE_OVERHEAD_TOKENS + estimateTokens(promptTitle(note.title)) + estimateTokens(note.bodyMarkdown)
  fun estimateNotesTokens(notes: List<PromptNote>): Int = notes.sumOf(::estimateNoteTokens)
  fun fitsSinglePass(notes: List<PromptNote>): Boolean =
    notes.size == 1 && estimateNotesTokens(notes) <= SINGLE_PASS_INPUT_TOKENS

  fun systemInstruction(language: String): String =
    "Summarize only the current note's supplied facts. Do not invent facts or relationships. " +
      "Reply in " + language + ". Use Markdown points without source labels or a preamble."

  fun singlePassPrompt(notes: List<PromptNote>, language: String): String {
    require(notes.size == 1) { "Each request must contain exactly one source" }
    return "Summarize this note in " + language + ".\n\n" + renderNote(notes.single()) +
      "\n\nKeep supported names, numbers and decisions. Return concise Markdown points."
  }

  fun mapPrompt(notes: List<PromptNote>, language: String): String {
    require(notes.size == 1) { "Each map request must contain one source segment" }
    return "Summarize this part of one note in " + language + ".\n\n" + renderNote(notes.single()) +
      "\n\nReturn 3 to 6 Markdown points. Preserve names, numbers and decisions from this part."
  }

  fun reducePrompt(partialSummaries: List<String>, language: String): String =
    "Condense these parts of the SAME note in " + language + ".\n\n" +
      renderSummaries(partialSummaries) +
      "\n\nKeep supported facts. Remove repetition. Return compact Markdown points."

  fun synthesisPrompt(partialSummaries: List<String>, language: String): String =
    "Write a final summary of this ONE note in " + language + ".\n\n" +
      renderSummaries(partialSummaries) +
      "\n\nKeep the important supported facts. Return Markdown points without a source label."

  fun requestTokens(prompt: String, language: String, outputTokens: Int): Int =
    estimateTokens(systemInstruction(language)) + estimateTokens(prompt) + outputTokens

  fun fitsRequest(prompt: String, language: String, outputTokens: Int): Boolean =
    requestTokens(prompt, language, outputTokens) <= CONTEXT_TOKENS

  /** Map/reduce input includes rendered user and system instructions, not just raw note text. */
  fun fitsIntermediate(prompt: String, language: String): Boolean =
    requestTokens(prompt, language, 0) <= MAP_INPUT_TOKENS &&
      fitsRequest(prompt, language, MAP_OUTPUT_TOKENS)

  fun mapBodyBudget(title: String, language: String): Int =
    MAP_INPUT_TOKENS - requestTokens(mapPrompt(listOf(PromptNote(title, "")), language), language, 0) - 2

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

  private fun promptTitle(title: String): String =
    title.replace(Regex("\\s+"), " ").trim().ifBlank { "Untitled note" }.take(PROMPT_TITLE_CHARS)

  private fun renderNote(note: PromptNote): String =
    "Note: " + promptTitle(note.title) + "\n" + note.bodyMarkdown.trim()

  private fun renderSummaries(summaries: List<String>): String =
    summaries.mapIndexed { index, text -> "Part " + (index + 1) + ":\n" + text.trim() }.joinToString("\n\n")
}
