package com.thoughts.app.ai.retrieval

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class LexicalTokenizerTest {
  private val tokenizer = LexicalTokenizer()

  @Test fun accentsCompositionCaseAndMarkdownNormalizeTogether() {
    assertEquals(listOf("reunion", "garcia", "garcia", "lucia", "ano", "ano"),
      tokenizer.tokenize("## REUNIÓN **García** Garci\u0301a [Lucía](año) ano"))
  }

  @Test fun bothFixedStopwordListsAreRemoved() {
    assertEquals(emptyList<String>(), tokenizer.tokenize(
      "a an and are as at be been being by for from in is it of on or that the these this those " +
        "to was were with al con de del el ella ellas ellos en es esa esas ese esos esta estas " +
        "este estos la las lo los o para por que se su sus un una unas unos y"))
  }

  @Test fun monthsQuestionWordsNegationAndNumbersSurvive() {
    assertEquals(listOf("may", "mayo", "when", "cuando", "no", "not", "2026", "11", "16", "16", "11", "2026", "x"),
      tokenizer.tokenize("May mayo when cuándo no not 2026-11-16 16/11/2026 X"))
  }

  @Test fun punctuationSplitsNamesWithoutStemmingOrPrefixes() {
    assertEquals(listOf("jean", "luc", "mar", "maria", "reuniones"),
      tokenizer.tokenize("Jean-Luc Mar María reuniones"))
  }

  @Test fun normalizationDoesNotDependOnTurkishDefaultLocale() {
    val previous = Locale.getDefault()
    try {
      Locale.setDefault(Locale.forLanguageTag("tr-TR"))
      assertEquals(listOf("istanbul", "i"), tokenizer.tokenize("ISTANBUL İ"))
    } finally { Locale.setDefault(previous) }
  }

  @Test fun emptyAndPunctuationQueriesHaveNoTokens() {
    listOf("", " \n\t", "!#[]—📝").forEach { assertEquals(emptyList<String>(), tokenizer.tokenize(it)) }
  }
}
