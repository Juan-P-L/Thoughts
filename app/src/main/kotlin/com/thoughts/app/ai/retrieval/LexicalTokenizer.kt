package com.thoughts.app.ai.retrieval

import java.text.Normalizer
import java.util.Locale

/** Version-1 bilingual normalization. Original source text and offsets are never modified. */
class LexicalTokenizer {
  fun tokenize(text: String, checkActive: () -> Unit = {}): List<String> {
    checkActive()
    val folded = MARKS.replace(Normalizer.normalize(text.lowercase(Locale.ROOT), Normalizer.Form.NFD), "")
    return buildList {
      WORD.findAll(folded).forEach { match ->
        checkActive()
        if (match.value !in STOPWORDS) add(match.value)
      }
    }
  }

  companion object {
    private val MARKS = Regex("\\p{M}+")
    private val WORD = Regex("[\\p{L}\\p{N}]+")
    private val STOPWORDS = (
      "a an and are as at be been being by for from in is it of on or that the these this those " +
        "to was were with al con de del el ella ellas ellos en es esa esas ese esos esta estas " +
        "este estos la las lo los o para por que se su sus un una unas unos y"
      ).split(' ').toSet()
  }
}
