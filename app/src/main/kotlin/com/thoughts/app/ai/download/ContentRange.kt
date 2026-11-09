package com.thoughts.app.ai.download

/**
 * Parsed `Content-Range` value.
 *
 * For a byte range, [start] and [end] are set. For an unsatisfied range the two are null and
 * [total] carries the object size.
 */
data class ParsedContentRange(
  val start: Long?,
  val end: Long?,
  val total: Long?,
) {
  val isUnsatisfied: Boolean get() = start == null
}

/** Builds the `Range` request header for resuming at [start]. */
fun rangeHeader(start: Long): String = "bytes=$start-"

/** Parses a byte range or an unsatisfied range; returns null for anything malformed. */
fun parseContentRange(value: String?): ParsedContentRange? {
  if (value == null) return null
  val trimmed = value.trim()
  if (!trimmed.startsWith("bytes ", ignoreCase = true)) return null
  val spec = trimmed.substring("bytes ".length).trim()
  val slash = spec.indexOf('/')
  if (slash <= 0 || slash == spec.lastIndex) return null

  val total = spec.substring(slash + 1).trim().toLongOrNull() ?: return null
  if (total < 0) return null

  val rangePart = spec.substring(0, slash).trim()
  if (rangePart == "*") return ParsedContentRange(start = null, end = null, total = total)

  val dash = rangePart.indexOf('-')
  if (dash <= 0 || dash == rangePart.lastIndex) return null
  val start = rangePart.substring(0, dash).toLongOrNull() ?: return null
  val end = rangePart.substring(dash + 1).toLongOrNull() ?: return null
  if (start < 0 || end < start) return null
  return ParsedContentRange(start = start, end = end, total = total)
}

/** 408, 429 and 5xx are transient and eligible for a resume retry. */
fun isTransientHttpStatus(statusCode: Int): Boolean =
  statusCode == 408 || statusCode == 429 || statusCode in 500..599

/** Other 4xx responses are fatal. 416 is handled separately because it can mean "already complete". */
fun isFatalHttpStatus(statusCode: Int): Boolean =
  statusCode in 400..499 && statusCode != 416 && !isTransientHttpStatus(statusCode)
