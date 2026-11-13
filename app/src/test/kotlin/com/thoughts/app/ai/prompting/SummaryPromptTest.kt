package com.thoughts.app.ai.prompting

import com.thoughts.app.domain.ai.SUMMARY_PROMPT_TEMPLATE_VERSION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPromptTest {
  @Test
  fun shortSingleSourceFitsAndCarriesItsFactsAndLanguage() {
    val notes = listOf(PromptNote("Alpha", "Body fact 41"))
    assertTrue(SummaryPrompt.fitsSinglePass(notes))
    val prompt = SummaryPrompt.singlePassPrompt(notes, "es")
    assertTrue(prompt.contains("Note: Alpha"))
    assertTrue(prompt.contains("Body fact 41"))
    assertTrue(prompt.contains("in es"))
    assertTrue(SummaryPrompt.fitsRequest(prompt, "es", 512))
  }

  @Test
  fun combinedSourcePromptsAreRejectedStructurally() {
    val notes = listOf(PromptNote("A", "one"), PromptNote("B", "two"))
    assertFalse(SummaryPrompt.fitsSinglePass(notes))
    try {
      SummaryPrompt.singlePassPrompt(notes, "en")
      throw AssertionError("Combined source request accepted")
    } catch (_: IllegalArgumentException) { }
    try {
      SummaryPrompt.mapPrompt(notes, "en")
      throw AssertionError("Combined map source request accepted")
    } catch (_: IllegalArgumentException) { }
  }

  @Test
  fun existingBudgetsAndVersionsRemainExplicit() {
    assertEquals(2_048, SummaryPrompt.CONTEXT_TOKENS)
    assertEquals(512, SummaryPrompt.OUTPUT_RESERVE_TOKENS)
    assertEquals(200, SummaryPrompt.PROMPT_RESERVE_TOKENS)
    assertEquals(1_336, SummaryPrompt.SINGLE_PASS_INPUT_TOKENS)
    assertEquals(1_100, SummaryPrompt.MAP_INPUT_TOKENS)
    assertEquals(160, SummaryPrompt.MAP_OUTPUT_TOKENS)
    assertEquals(3, SummaryPrompt.MAX_MAP_LEVELS)
    assertEquals("summary-v2", SummaryPrompt.TEMPLATE_VERSION)
    assertEquals(SUMMARY_PROMPT_TEMPLATE_VERSION, SummaryPrompt.TEMPLATE_VERSION)
  }

  @Test
  fun titleIsBoundedAndRenderedRequestAccountingIncludesInstructionsAndOutput() {
    val title = ("long\n# injected ").repeat(3_000)
    val budget = SummaryPrompt.mapBodyBudget(title, "es")
    assertTrue(budget > 0)
    val segment = "x".repeat(SummaryPrompt.maxCharsForTokens(budget))
    val prompt = SummaryPrompt.mapPrompt(listOf(PromptNote(title, segment)), "es")
    assertTrue(SummaryPrompt.fitsIntermediate(prompt, "es"))
    assertTrue(SummaryPrompt.estimateTokens(SummaryPrompt.systemInstruction("es")) +
      SummaryPrompt.estimateTokens(prompt) + 160 <= 2_048)
    assertFalse(prompt.contains("\n# injected"))
    assertFalse(SummaryPrompt.fitsRequest("x".repeat(10_000), "es", 512))
  }

  @Test
  fun estimatorIsConservativeAndLongBodyCannotUseOnePass() {
    assertEquals(0, SummaryPrompt.estimateTokens(" "))
    assertEquals(2, SummaryPrompt.estimateTokens("abcde"))
    assertFalse(SummaryPrompt.fitsSinglePass(listOf(PromptNote("Big", "word ".repeat(2_000)))))
  }

  @Test
  fun segmentationIsBoundedAndDoesNotOmitNonWhitespaceContent() {
    val body = "FIRST fact 1.\n\n" + "Repeated fact 17. ".repeat(300) + "\n\nLAST fact 9."
    val pieces = SummaryPrompt.segmentBody(body, 50)
    assertTrue(pieces.size > 1)
    assertTrue(pieces.all { it.length <= 200 && it.isNotBlank() })
    assertEquals(body.filterNot { it.isWhitespace() },
      pieces.joinToString("").filterNot { it.isWhitespace() })
    assertEquals(listOf("One paragraph.\n\nTwo."),
      SummaryPrompt.segmentBody("One paragraph.\n\nTwo."))
  }

  @Test
  fun intermediateAndFinalInstructionsExplicitlyReferToOneNote() {
    assertTrue(SummaryPrompt.reducePrompt(listOf("fact 17", "fact 29"), "en").contains("SAME note"))
    assertTrue(SummaryPrompt.synthesisPrompt(listOf("fact 17"), "es").contains("ONE note"))
    assertTrue(SummaryPrompt.systemInstruction("es").contains("Reply in es"))
    assertTrue(SummaryPrompt.systemInstruction("es").contains("Do not invent"))
  }
}
