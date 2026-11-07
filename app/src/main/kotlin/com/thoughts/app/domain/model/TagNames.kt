package com.thoughts.app.domain.model

/**
 * Canonical form used for tag equality and uniqueness: trimmed and lower-cased.
 * Kotlin's `lowercase()` is locale-independent, which keeps tags stable across devices.
 */
fun normalizeTagName(raw: String): String = raw.trim().lowercase()
