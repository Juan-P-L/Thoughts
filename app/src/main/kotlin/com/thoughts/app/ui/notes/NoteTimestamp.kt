package com.thoughts.app.ui.notes

/** Coarse, locale-independent bucket for a note's relative update time. */
enum class RelativeTimeUnit {
  JUST_NOW,
  MINUTES,
  HOURS,
  DAYS,
}

data class RelativeTime(val unit: RelativeTimeUnit, val amount: Long = 0)

private const val MINUTE_MS = 60_000L
private const val HOUR_MS = 60 * MINUTE_MS
private const val DAY_MS = 24 * HOUR_MS

/**
 * Buckets the age of a note so screenshots stay deterministic. Formatting to localized copy happens
 * in the UI with string resources.
 */
fun relativeTime(nowMillis: Long, thenMillis: Long): RelativeTime {
  val elapsed = (nowMillis - thenMillis).coerceAtLeast(0)
  return when {
    elapsed < MINUTE_MS -> RelativeTime(RelativeTimeUnit.JUST_NOW)
    elapsed < HOUR_MS -> RelativeTime(RelativeTimeUnit.MINUTES, elapsed / MINUTE_MS)
    elapsed < DAY_MS -> RelativeTime(RelativeTimeUnit.HOURS, elapsed / HOUR_MS)
    else -> RelativeTime(RelativeTimeUnit.DAYS, elapsed / DAY_MS)
  }
}
