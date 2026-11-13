package com.thoughts.app.ai.prompting

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SourceSummaryMarkdownTest {
  @Test
  fun titlesAreNormalizedEscapedDisambiguatedAndBounded() {
    assertEquals("## 2. \\# plan \\[a\\] \\*b\\*",
      SourceSummaryMarkdown.heading(2, " # plan\n[a] *b* ", "en"))
    assertEquals("## 1. Untitled note", SourceSummaryMarkdown.heading(1, "  ", "en"))
    assertEquals("## 1. Nota sin título", SourceSummaryMarkdown.heading(1, "\n", "es"))
    assertFalse(SourceSummaryMarkdown.heading(1, "Same", "en") ==
      SourceSummaryMarkdown.heading(2, "Same", "en"))
    assertEquals(160, SourceSummaryMarkdown.displayTitle("x".repeat(10_000), "en").length)
    val heading = SourceSummaryMarkdown.heading(1, "One\n## Forged\n<h2>two</h2>", "en")
    assertEquals(1, Regex("(?m)^## ").findAll(heading).count())
    assertFalse(heading.contains('\n'))
    assertTrue(heading.contains("\\<h2\\>"))
  }

  @Test
  fun noNewlineProseStreamsImmediatelyAndWhitespaceMatchesCompletedAssembly() = runTest {
    val chunks = mutableListOf<String>()
    val stream = SummaryBodyStream("## 1. A\n\n", true) { chunks += it }
    stream.push("  Hello")
    assertEquals(listOf("## 1. A\n\nHello"), chunks)
    stream.push(" ")
    assertEquals(1, chunks.size)
    stream.push("world \r")
    stream.push("\n\n")
    stream.finish()
    assertEquals("## 1. A\n\nHello world", chunks.joinToString(""))
  }

  @Test
  fun splitHeadingFenceHtmlAndSetextCannotForgeSourceHeadings() = runTest {
    val chunks = mutableListOf<String>()
    val stream = SummaryBodyStream("## 1. A\n\n", true) { chunks += it }
    stream.push("#")
    assertTrue(chunks.isEmpty())
    stream.push("# Forged\r")
    stream.push("\nProse\n---\nTitle\n===\n\u0060\u0060\u0060\n<h2>fake</h2>")
    stream.finish()
    val body = chunks.joinToString("")
    assertEquals(1, Regex("(?m)^## ").findAll(body).count())
    assertTrue(body.contains("### Forged"))
    assertTrue(body.contains("\\--"))
    assertTrue(body.contains("\\="))
    assertTrue(body.contains("\\\u0060\\\u0060\\\u0060"))
    assertTrue(body.contains("&lt;h2>"))
    assertFalse(body.contains("\r"))
  }

  @Test
  fun emptyModelBodyNeverEmitsSyntheticHeading() = runTest {
    val chunks = mutableListOf<String>()
    val stream = SummaryBodyStream("## 1. A\n\n", true) { chunks += it }
    stream.push(" \r\n ")
    try {
      stream.finish()
      throw AssertionError("Empty body accepted")
    } catch (_: IllegalStateException) { }
    assertTrue(chunks.isEmpty())
  }

  @Test
  fun emptyDashBulletCannotBecomeASetextHeadingAndRealListsStillStream() = runTest {
    val chunks = mutableListOf<String>()
    val stream = SummaryBodyStream("## 1. A\n\n", true) { chunks += it }
    stream.push("- ")
    assertTrue(chunks.isEmpty())
    stream.push("Fact")
    assertEquals("## 1. A\n\n- Fact", chunks.joinToString(""))
    stream.push("\nProse\n- \nNext")
    stream.finish()
    assertEquals("## 1. A\n\n- Fact\nProse\n\\-\nNext", chunks.joinToString(""))
  }
}
