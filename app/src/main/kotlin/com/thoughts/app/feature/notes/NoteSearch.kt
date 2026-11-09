package com.thoughts.app.feature.notes

import java.text.Normalizer
import java.util.Locale

/** Local, deterministic lexical matching for note titles and Markdown bodies. */
internal object NoteSearch {

  /** Returns all notes for a blank/punctuation-only query; otherwise matches every query term. */
  fun rank(items: List<NoteListItem>, query: String): List<NoteListItem> {
    val queryTerms = tokenize(query).distinct()
    if (queryTerms.isEmpty()) return items

    val phrase = normalize(query).trim()
    return items
      .mapNotNull { item ->
        val title = normalize(item.note.title)
        val body = normalize(item.note.bodyMarkdown)
        val titleTerms = tokenize(title).toSet()
        val bodyTerms = tokenize(body).toSet()
        if (queryTerms.any { it !in titleTerms && it !in bodyTerms }) return@mapNotNull null

        val score =
          queryTerms.sumOf { term ->
            (if (term in titleTerms) TITLE_TERM_SCORE else 0) +
              (if (term in bodyTerms) BODY_TERM_SCORE else 0)
          } +
            (if (phrase.isNotEmpty() && title.contains(phrase)) TITLE_PHRASE_BONUS else 0) +
            (if (phrase.isNotEmpty() && body.contains(phrase)) BODY_PHRASE_BONUS else 0)
        item to score
      }
      .sortedByDescending { (_, score) -> score }
      .map { (item, _) -> item }
  }

  /** True only when [query] contains at least one Unicode letter or digit token. */
  fun hasSearchTerms(query: String): Boolean = tokenize(query).isNotEmpty()

  private fun tokenize(value: String): List<String> =
    TOKEN_REGEX.findAll(normalize(value)).map { match -> match.value }.toList()

  private fun normalize(value: String): String =
    Normalizer.normalize(value.lowercase(Locale.ROOT), Normalizer.Form.NFD)
      .filterNot { character -> Character.getType(character) == Character.NON_SPACING_MARK.toInt() }

  // A term hit in the title is worth four times a body hit, and a contiguous normalized phrase hit
  // adds a larger title boost than a body boost. Notes matching only in the body therefore always
  // rank below notes matching the same term in the title; equal scores keep repository order.
  private const val TITLE_TERM_SCORE = 4
  private const val BODY_TERM_SCORE = 1
  private const val TITLE_PHRASE_BONUS = 6
  private const val BODY_PHRASE_BONUS = 2
  private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")
}
