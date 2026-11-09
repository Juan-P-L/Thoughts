package com.thoughts.app.feature.notes

import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteSearchTest {

  private val titleHit = item(id = 1, title = "Coast trip", body = "Plan a quiet weekend", updatedAt = 1)
  private val bodyHit = item(id = 2, title = "Weekend", body = "Book a trip to the coast", updatedAt = 2)
  private val irrelevant = item(id = 3, title = "Groceries", body = "Milk and eggs", updatedAt = 3)

  @Test
  fun titleMatchesRankAheadOfBodyMatchesAndTiesKeepInputOrder() {
    // Scoring constants: TITLE_TERM_SCORE=4, BODY_TERM_SCORE=1, TITLE_PHRASE_BONUS=6,
    // BODY_PHRASE_BONUS=2. A title hit is therefore always worth more than a body-only hit.
    val tiedBodyHit = item(id = 4, title = "Weekend plan", body = "Trip to the coast", updatedAt = 0)

    assertEquals(
      listOf(titleHit, bodyHit, tiedBodyHit),
      NoteSearch.rank(listOf(bodyHit, tiedBodyHit, titleHit), "coast trip"),
    )
  }

  @Test
  fun everyDistinctQueryTermMustAppearInTitleOrBody() {
    assertEquals(listOf(titleHit, bodyHit), NoteSearch.rank(listOf(titleHit, bodyHit, irrelevant), "coast trip"))
    assertEquals(listOf(titleHit, bodyHit), NoteSearch.rank(listOf(titleHit, bodyHit), "coast coast"))
  }

  @Test
  fun partialWordPrefixesMatchWhileTypingSoResultsDoNotDisappear() {
    val strength =
      item(id = 9, title = "Strength plan", body = "Progressive overload", updatedAt = 4)

    assertEquals(listOf(strength), NoteSearch.rank(listOf(strength), "stre"))
    assertEquals(listOf(strength), NoteSearch.rank(listOf(strength), "stren"))
    assertEquals(listOf(strength), NoteSearch.rank(listOf(strength), "strength"))
    assertEquals(listOf(strength), NoteSearch.rank(listOf(strength), "strength plan"))
  }

  @Test
  fun eachPartialTermMustPrefixMatchATitleOrBodyToken() {
    val splitAcrossFields = item(id = 9, title = "Strength", body = "Daily plan", updatedAt = 4)

    assertEquals(listOf(splitAcrossFields), NoteSearch.rank(listOf(splitAcrossFields), "stre pla"))
    assertTrue(NoteSearch.rank(listOf(splitAcrossFields), "stre groc").isEmpty())
  }

  @Test
  fun onlyTokenPrefixesMatchSoInnerFragmentsAndLongerWordsAreExcluded() {
    val strength =
      item(id = 9, title = "Strength plan", body = "Progressive overload", updatedAt = 4)
    val stretch = item(id = 10, title = "Stretch", body = "Mobility", updatedAt = 5)

    assertTrue(NoteSearch.rank(listOf(strength, stretch), "trength").isEmpty())
    assertTrue(NoteSearch.rank(listOf(strength, stretch), "strengths").isEmpty())
    assertEquals(listOf(strength), NoteSearch.rank(listOf(strength, stretch), "stre pl"))
  }

  @Test
  fun partialTitleBodyAndTagOnlyMatchesAreRejectedUnlessEveryTermMatchesTitleOrBody() {
    val partial = item(id = 6, title = "Coast", body = "Plan a quiet weekend", updatedAt = 0)
    val splitAcrossFields = item(id = 7, title = "Coast", body = "Book the trip", updatedAt = 0)
    val tagOnly =
      item(
        id = 8,
        title = "Weekend",
        body = "Plan a quiet weekend",
        updatedAt = 0,
        tags = listOf(Tag(id = 1, name = "Coast trip", createdAt = 1_000)),
      )

    assertEquals(
      listOf(splitAcrossFields),
      NoteSearch.rank(listOf(partial, splitAcrossFields, tagOnly), "coast trip"),
    )
  }

  @Test
  fun matchingIgnoresCaseAndSpanishDiacriticsOnBothSides() {
    val spanish = item(id = 5, title = "Plan de verano", body = "Viaje a la costa", updatedAt = 0)
    val uppercaseAccented =
      item(id = 6, title = "CAFÉ DE AÑO", body = "Canción del verano", updatedAt = 0)

    assertEquals(listOf(spanish), NoteSearch.rank(listOf(spanish), "VERANO"))
    assertEquals(listOf(spanish), NoteSearch.rank(listOf(spanish), "viaje costa"))
    assertEquals(listOf(uppercaseAccented), NoteSearch.rank(listOf(uppercaseAccented), "cafe ano"))
    assertEquals(
      listOf(uppercaseAccented),
      NoteSearch.rank(listOf(uppercaseAccented), "cancion verano"),
    )
  }

  @Test
  fun blankOrPunctuationOnlyQueryKeepsRepositoryOrderAndHasNoSearchTerms() {
    val items = listOf(bodyHit, titleHit, irrelevant)

    assertEquals(items, NoteSearch.rank(items, "  "))
    assertEquals(items, NoteSearch.rank(items, "?!"))
    assertFalse(NoteSearch.hasSearchTerms("  "))
    assertFalse(NoteSearch.hasSearchTerms("?!"))
    assertTrue(NoteSearch.hasSearchTerms("coast trip"))
  }

  private fun item(
    id: Long,
    title: String,
    body: String,
    updatedAt: Long,
    tags: List<Tag> = emptyList(),
  ) =
    NoteListItem(
      note =
        Note(
          id = id,
          title = title,
          bodyMarkdown = body,
          origin = NoteOrigin.USER,
          createdAt = 1_000,
          updatedAt = updatedAt,
          indexState = IndexState.NOT_INDEXED,
        ),
      tags = tags,
    )
}
