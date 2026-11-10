package com.thoughts.app.ai.prompting

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SummaryPromptTest {

  @Test
  fun shortSelectionFitsOnePassAndRendersTitlesAndBodies() {
    val notes =
      listOf(
        PromptNote("Alpha", "Body of alpha"),
        PromptNote("Beta", "Body of beta"),
      )

    assertTrue(SummaryPrompt.fitsSinglePass(notes))
    val prompt = SummaryPrompt.singlePassPrompt(notes, "es")
    assertTrue(prompt.contains("Note 1: Alpha"))
    assertTrue(prompt.contains("Body of alpha"))
    assertTrue(prompt.contains("Note 2: Beta"))
    assertTrue(prompt.contains("in es"))
    assertFalse(prompt.contains("Part 1:"))
  }

  @Test
  fun longSelectionDoesNotFitOnePass() {
    val body = "word ".repeat(2_000)
    val notes = listOf(PromptNote("Big", body))

    assertFalse(SummaryPrompt.fitsSinglePass(notes))
  }

  @Test
  fun budgetReservesOutputAndPromptTokens() {
    assertEquals(2_048, SummaryPrompt.CONTEXT_TOKENS)
    assertEquals(512, SummaryPrompt.OUTPUT_RESERVE_TOKENS)
    assertEquals(200, SummaryPrompt.PROMPT_RESERVE_TOKENS)
    assertEquals(1_336, SummaryPrompt.SINGLE_PASS_INPUT_TOKENS)
  }

  @Test
  fun estimateIsConservativeAndBlankCostsNothing() {
    assertEquals(0, SummaryPrompt.estimateTokens("   "))
    assertEquals(1, SummaryPrompt.estimateTokens("ab"))
    assertEquals(2, SummaryPrompt.estimateTokens("abcde"))
    assertEquals(
      SummaryPrompt.NOTE_OVERHEAD_TOKENS + 2,
      SummaryPrompt.estimateNoteTokens(PromptNote("ab", "cd")),
    )
  }

  @Test
  fun systemInstructionCarriesTheReplyLanguage() {
    val instruction = SummaryPrompt.systemInstruction("en")
    assertTrue(instruction.contains("only"))
    assertTrue(instruction.contains("Reply in en"))
  }

  @Test
  fun segmentBodySplitsAnOversizedParagraphIntoBoundedPieces() {
    val paragraph = "Sentence number one. ".repeat(200)
    val segments = SummaryPrompt.segmentBody(paragraph, maxTokens = 50)

    assertTrue(segments.size > 1)
    assertTrue(segments.all { it.length <= SummaryPrompt.maxCharsForTokens(50) })
    assertTrue(segments.all { it.isNotBlank() })
  }

  @Test
  fun segmentBodyKeepsShortBodiesWhole() {
    assertEquals(listOf("One paragraph.\n\nTwo."), SummaryPrompt.segmentBody("One paragraph.\n\nTwo."))
  }

  @Test
  fun mapAndSynthesisPromptsNameThePart() {
    val map = SummaryPrompt.mapPrompt(listOf(PromptNote("Alpha", "Body")), "en")
    assertTrue(map.contains("this part"))
    assertTrue(map.contains("Note 1: Alpha"))

    val synthesis = SummaryPrompt.synthesisPrompt(listOf("part summary"), "en")
    assertTrue(synthesis.contains("final summary"))
    assertTrue(synthesis.contains("Part 1:"))
  }
}
