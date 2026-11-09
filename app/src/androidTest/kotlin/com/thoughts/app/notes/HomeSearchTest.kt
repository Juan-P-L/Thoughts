package com.thoughts.app.notes

import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
import com.thoughts.app.R
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeSearchTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Before fun cleanBefore() = clearLibrary()
  @After fun cleanAfter() = clearLibrary()

  @Test
  fun queryFindsTitlesAndBodiesCombinesWithTagsAndClearsIndependently() {
    val work = seedTag("Work")
    val titleHit = seedNote("Coast trip", "Plan a quiet weekend", 3_000)
    val bodyHit = seedNote("Weekend", "Book a trip to the coast", 2_000)
    seedNote("Groceries", "Milk and eggs", 1_000)
    runBlocking { noteTagRepository().add(bodyHit.id, work.id, 1_000) }

    waitForNotes(3)
    composeTestRule
      .onNodeWithTag("notes_search_field")
      .assertContentDescriptionEquals(composeTestRule.activity.getString(R.string.notes_search_hint))
    composeTestRule.onNodeWithTag("notes_search_field").performTextInput("coast trip")
    waitForCondition { hasNote("Coast trip") && hasNote("Weekend") && !hasNote("Groceries") }
    composeTestRule.onNodeWithText("Coast trip").assertIsDisplayed()
    composeTestRule.onNodeWithText("Weekend").assertIsDisplayed()

    composeTestRule.onNodeWithTag("tag_filter_chip").performClick()
    waitForCondition { hasNote("Weekend") && !hasNote("Coast trip") }
    composeTestRule.onNodeWithText("Weekend").assertIsDisplayed()
    composeTestRule.onAllNodesWithText("Coast trip").assertCountEquals(0)

    composeTestRule.onNodeWithTag("notes_search_clear").performClick()
    waitForCondition { hasNote("Weekend") && !hasNote("Coast trip") }
    composeTestRule.onNodeWithTag("tag_filter_chip").assertIsDisplayed()
    composeTestRule.onAllNodesWithText("Groceries").assertCountEquals(0)
  }

  @Test
  fun noResultsStateOffersClearSearch() {
    seedNote("Coast trip", "Plan a weekend", 2_000)
    waitForNotes(1)

    composeTestRule.onNodeWithTag("notes_search_field").performTextInput("unfindable phrase")
    waitForCondition {
      composeTestRule.onAllNodesWithTag("notes_no_matches_title").fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("notes_no_matches_title").assertIsDisplayed()
    composeTestRule.onNodeWithTag("notes_clear_search").performClick()
    waitForCondition { hasNote("Coast trip") }
    composeTestRule.onNodeWithText("Coast trip").assertIsDisplayed()
  }

  @Test
  fun typingAPartialWordKeepsMatchingNotesInsteadOfShowingNoResults() {
    seedNote("Strength plan", "Progressive overload", 2_000)
    waitForNotes(1)

    composeTestRule.onNodeWithTag("notes_search_field").performTextInput("stre")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Strength plan").assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("notes_no_matches_title").assertCountEquals(0)

    composeTestRule.onNodeWithTag("notes_search_field").performTextInput("ngth")
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithText("Strength plan").assertIsDisplayed()
    composeTestRule.onAllNodesWithTag("notes_no_matches_title").assertCountEquals(0)

    composeTestRule.onNodeWithTag("notes_search_field").performTextInput("zzz")
    waitForCondition {
      composeTestRule.onAllNodesWithTag("notes_no_matches_title").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun seedTag(name: String): Tag = runBlocking { tagRepository().getOrCreate(name, 1_000) }

  private fun seedNote(title: String, body: String, updatedAt: Long): Note =
    runBlocking {
      notesRepository().create(
        Note(
          title = title,
          bodyMarkdown = body,
          origin = NoteOrigin.USER,
          createdAt = 1_000,
          updatedAt = updatedAt,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }

  private fun hasNote(title: String) =
    composeTestRule.onAllNodesWithText(title).fetchSemanticsNodes().isNotEmpty()

  private fun waitForNotes(count: Int) {
    waitForCondition {
      composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().size == count
    }
  }

  private fun waitForCondition(condition: () -> Boolean) {
    composeTestRule.waitUntil(timeoutMillis = 5_000, condition = condition)
  }
}
