package com.thoughts.app.ai.embedding

import com.thoughts.app.domain.embedding.EmbeddingInput
import com.thoughts.app.domain.embedding.EmbeddingRole
import kotlin.math.ceil

/**
 * Bounds embedding input to the model's 512-token budget.
 *
 * MediaPipe does not expose the tokenizer, so the budget is a deliberately conservative character
 * estimate: `ceil(codePoints / 3)` per text plus a fixed reserve for the retrieval template that the
 * runtime wraps around it (`title: … | text: …` for documents, `task: … | query: …` for queries).
 * The estimate over-counts, so an input that fits here also fits the real tokenizer.
 *
 * Rules:
 * - Ends are trimmed; inner text is never rewritten, so the stored chunk text and its offsets stay
 *   the source of truth.
 * - A title is trimmed, bounded to [TITLE_MAX_CODE_POINTS], and dropped for queries. A blank title
 *   becomes `null`, which is what the runtime renders as "none".
 * - Text over budget is truncated at the last whitespace boundary that fits. Truncation works on
 *   code points, so a surrogate pair (emoji or any non-BMP character) is never split.
 * - An in-budget input is returned unchanged apart from trimming, and the result is deterministic.
 *
 * This is the only place the 512-token limit is enforced.
 */
class EmbeddingInputFormatter {

  fun format(input: EmbeddingInput): EmbeddingInput {
    val title =
      if (input.role == EmbeddingRole.DOCUMENT) boundTitle(input.title) else null
    val text = input.text.trim()
    val titleTokens = title?.let(::estimateTokens) ?: 0
    val textTokens =
      (MAX_MODEL_TOKENS - templateReserve(input.role) - titleTokens).coerceAtLeast(1)
    val fitted = truncateAtWordBoundary(text, maxCodePoints = textTokens * CODE_POINTS_PER_TOKEN)
    return EmbeddingInput(role = input.role, title = title, text = fitted)
  }

  /** Conservative token estimate for [text], rounded up so a partial group still counts. */
  fun estimateTokens(text: String): Int {
    val codePoints = text.codePointCount(0, text.length)
    return ceil(codePoints.toDouble() / CODE_POINTS_PER_TOKEN).toInt()
  }

  /** Tokens a formatted input occupies under the conservative estimate. */
  fun estimatedTokens(formatted: EmbeddingInput): Int =
    estimateTokens(formatted.text) +
      (formatted.title?.let(::estimateTokens) ?: 0) +
      templateReserve(formatted.role)

  private fun templateReserve(role: EmbeddingRole): Int =
    when (role) {
      EmbeddingRole.DOCUMENT -> DOCUMENT_TEMPLATE_RESERVE_TOKENS
      EmbeddingRole.QUERY -> QUERY_TEMPLATE_RESERVE_TOKENS
    }

  private fun boundTitle(title: String?): String? {
    val trimmed = title?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return takeCodePoints(trimmed, TITLE_MAX_CODE_POINTS)
  }

  /** At most [maxCodePoints] code points, never half of a surrogate pair. */
  private fun takeCodePoints(text: String, maxCodePoints: Int): String {
    val codePoints = text.codePointCount(0, text.length)
    if (codePoints <= maxCodePoints) return text
    return text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
  }

  private fun truncateAtWordBoundary(text: String, maxCodePoints: Int): String {
    val codePoints = text.codePointCount(0, text.length)
    if (codePoints <= maxCodePoints) return text
    val prefix = text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
    val lastWhitespace = prefix.indexOfLast { it.isWhitespace() }
    // text was trimmed, so the first character is not whitespace and every cut keeps content.
    val cut = if (lastWhitespace > 0) prefix.substring(0, lastWhitespace) else prefix
    return cut.trimEnd()
  }

  companion object {
    /** The pinned EmbeddingGemma 300M artifact's maximum sequence length. */
    const val MAX_MODEL_TOKENS = 512

    /** Conservative characters (code points) per token; the real tokenizer packs more. */
    const val CODE_POINTS_PER_TOKEN = 3

    /** Bound for the note title that rides inside each document input. */
    const val TITLE_MAX_CODE_POINTS = 200

    /** `"title: "` + `" | text: "` plus headroom for the model's own special tokens. */
    const val DOCUMENT_TEMPLATE_RESERVE_TOKENS = 8

    /** `"task: search result | query: "` plus headroom for the model's own special tokens. */
    const val QUERY_TEMPLATE_RESERVE_TOKENS = 12
  }
}
