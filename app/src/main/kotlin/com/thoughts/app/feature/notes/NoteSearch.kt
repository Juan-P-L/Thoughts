package com.thoughts.app.feature.notes

import java.text.Normalizer
import java.util.Locale

/** Local, deterministic lexical matching for note titles and Markdown bodies. */
internal object NoteSearch {

  /**
   * Returns all notes for a blank/punctuation-only query; otherwise keeps notes where every query term
   * is a prefix of a title or body token, so search-as-you-type narrows the list instead of showing an
   * empty state before a word is complete.
   */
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
        if (queryTerms.any { term -> !titleTerms.matchesPrefix(term) && !bodyTerms.matchesPrefix(term) }) {
          return@mapNotNull null
        }

        val score =
          queryTerms.sumOf { term ->
            (if (titleTerms.matchesPrefix(term)) TITLE_TERM_SCORE else 0) +
              (if (bodyTerms.matchesPrefix(term)) BODY_TERM_SCORE else 0)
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

  private fun Set<String>.matchesPrefix(term: String): Boolean = any { token -> token.startsWith(term) }

  // A term hit in the title is worth four times a body hit, and a contiguous normalized phrase hit
  // adds a larger title boost than a body boost. Notes matching only in the body therefore always
  // rank below notes matching the same term in the title; equal scores keep repository order. A
  // completing word gains the same score as an exact token because terms match token prefixes.
  private const val TITLE_TERM_SCORE = 4
  private const val BODY_TERM_SCORE = 1
  private const val TITLE_PHRASE_BONUS = 6
  private const val BODY_PHRASE_BONUS = 2
  private val TOKEN_REGEX = Regex("[\\p{L}\\p{N}]+")
}
