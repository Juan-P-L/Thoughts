package com.thoughts.app.notes

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
import com.thoughts.app.R
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TagManagementTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Before
  fun cleanBefore() {
    clearLibrary()
  }

  @After
  fun cleanAfter() {
    clearLibrary()
  }

  private fun string(resId: Int, vararg args: Any): String =
    composeTestRule.activity.getString(resId, *args)

  @Test
  fun addsAndRemovesATag() {
    createNoteThroughUi(title = "Tagged note", body = "Some body")
    composeTestRule.onNodeWithText("Tagged note").assertIsDisplayed()

    composeTestRule.onNodeWithTag("note_card").performClick()
    waitForEditorTags()

    addTagThroughUi("Work")
    composeTestRule.onAllNodesWithTag("note_tag_chip").assertCountEquals(1)
    composeTestRule
      .onNodeWithContentDescription(string(R.string.tag_remove, "Work"))
      .assertIsDisplayed()

    goBackToList()
    waitForCondition("card tag chip") {
      composeTestRule.onAllNodesWithTag("note_card_tag").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNode(hasTestTag("note_card_tag") and hasText("Work")).assertIsDisplayed()
    composeTestRule.onNode(hasTestTag("tag_filter_chip") and hasText("Work")).assertIsDisplayed()

    composeTestRule.onNodeWithTag("note_card").performClick()
    waitForEditorTags()
    composeTestRule
      .onNodeWithContentDescription(string(R.string.tag_remove, "Work"))
      .performClick()
    waitForCondition("editor chip removed") {
      composeTestRule.onAllNodesWithTag("note_tag_chip").fetchSemanticsNodes().isEmpty()
    }

    goBackToList()
    waitForCondition("card and filter chips removed") {
      composeTestRule.onAllNodesWithTag("note_card_tag").fetchSemanticsNodes().isEmpty() &&
        composeTestRule.onAllNodesWithTag("tag_filter_row").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onAllNodesWithTag("note_card_tag").assertCountEquals(0)
    composeTestRule.onAllNodesWithTag("tag_filter_row").assertCountEquals(0)
  }

  @Test
  fun addingSameTagInDifferentCaseKeepsOneChip() {
    createNoteThroughUi(title = "Case note", body = "Some body")
    composeTestRule.onNodeWithTag("note_card").performClick()
    waitForEditorTags()

    addTagThroughUi("Work")
    composeTestRule.onAllNodesWithTag("note_tag_chip").assertCountEquals(1)

    composeTestRule.onNodeWithTag("note_tag_input").performTextInput("work")
    composeTestRule.onNodeWithTag("note_tag_add").performClick()
    waitForCondition("second case-insensitive submission settled") {
      runBlocking { tagRepository().listAll().size == 1 } &&
        tagInputText() == ""
    }

    composeTestRule.onAllNodesWithTag("note_tag_chip").assertCountEquals(1)
    val tags = runBlocking { tagRepository().listAll() }
    assertEquals(1, tags.size)
    assertEquals("Work", tags.single().name)
  }

  @Test
  fun filtersByOneAndTwoTags() {
    seedLibrary()

    filterChip("Work").performClick()
    waitForCondition("one-tag filter") {
      noteTitles() == setOf("A", "B")
    }
    composeTestRule.onNodeWithText("A").assertIsDisplayed()
    composeTestRule.onNodeWithText("B").assertIsDisplayed()
    composeTestRule.onAllNodesWithText("C").assertCountEquals(0)

    filterChip("Urgent").performClick()
    waitForCondition("two-tag intersection") {
      noteTitles() == setOf("B")
    }
    composeTestRule.onNodeWithText("B").assertIsDisplayed()
    composeTestRule.onAllNodesWithText("A").assertCountEquals(0)
    composeTestRule.onAllNodesWithText("C").assertCountEquals(0)
    filterChip("Work").assertIsSelected()
    filterChip("Urgent").assertIsSelected()
  }

  @Test
  fun filteredEmptyStateClears() {
    seedLibrary()

    filterChip("Work").performClick()
    filterChip("Personal").performClick()
    waitForCondition("filtered empty state") {
      composeTestRule.onAllNodesWithTag("notes_no_matches_title").fetchSemanticsNodes().isNotEmpty()
    }

    composeTestRule.onNodeWithTag("notes_no_matches_title").assertIsDisplayed()
    composeTestRule.onNodeWithTag("notes_clear_filters").assertIsDisplayed()
    composeTestRule.onNodeWithTag("tag_filter_row").assertIsDisplayed()
    composeTestRule
      .onNodeWithText(string(R.string.notes_no_matches_title))
      .assertIsDisplayed()

    composeTestRule.onNodeWithTag("notes_clear_filters").performClick()
    waitForCondition("all notes after clearing") {
      noteTitles() == setOf("A", "B", "C")
    }
    composeTestRule.onNodeWithText("A").assertIsDisplayed()
    composeTestRule.onNodeWithText("B").assertIsDisplayed()
    composeTestRule.onNodeWithText("C").assertIsDisplayed()
  }

  @Test
  fun filterStateSurvivesNavigationAndRecreation() {
    seedLibrary()

    filterChip("Work").performClick()
    filterChip("Urgent").performClick()
    waitForCondition("two-tag filter") { noteTitles() == setOf("B") }

    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").performClick()
    waitForCondition("filters after tab switch") {
      noteTitles() == setOf("B") &&
        filterChip("Work").fetchSemanticsNode().config.getOrNull(SemanticsProperties.Selected) == true
    }

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitForIdle()
    waitForCondition("filters after recreation") {
      composeTestRule.onAllNodesWithTag("tag_filter_chip").fetchSemanticsNodes().isNotEmpty() &&
        noteTitles() == setOf("B")
    }

    filterChip("Work").assertIsSelected()
    filterChip("Urgent").assertIsSelected()
    filterChip("Personal").assertIsNotSelected()
    composeTestRule.onNodeWithText("B").assertIsDisplayed()
  }

  private fun seedLibrary() {
    val work = seedTag("Work")
    val urgent = seedTag("Urgent")
    val personal = seedTag("Personal")
    val a = seedNote(title = "A", updatedAt = 3_000)
    val b = seedNote(title = "B", updatedAt = 2_000)
    val c = seedNote(title = "C", updatedAt = 1_000)
    runBlocking {
      noteTagRepository().add(a.id, work.id, 1_000)
      noteTagRepository().add(b.id, work.id, 1_000)
      noteTagRepository().add(b.id, urgent.id, 1_000)
      noteTagRepository().add(c.id, personal.id, 1_000)
    }

    waitForCondition("seeded notes") { noteTitles() == setOf("A", "B", "C") }
    waitForCondition("filter row") {
      composeTestRule.onAllNodesWithTag("tag_filter_chip").fetchSemanticsNodes().size == 3
    }
  }

  private fun seedTag(name: String): Tag =
    runBlocking { tagRepository().getOrCreate(name, 1_000) }

  private fun seedNote(title: String, updatedAt: Long): Note =
    runBlocking {
      notesRepository().create(
        Note(
          title = title,
          bodyMarkdown = "body",
          origin = NoteOrigin.USER,
          createdAt = 1_000,
          updatedAt = updatedAt,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }

  private fun createNoteThroughUi(title: String, body: String) {
    waitForList()
    composeTestRule.onNodeWithTag("notes_new_note").performClick()
    waitForEditor()

    composeTestRule.onNodeWithTag("note_editor_title").performClick()
    composeTestRule.onNodeWithTag("note_editor_title").performTextInput(title)
    composeTestRule.onNodeWithTag("note_editor_body").performClick()
    composeTestRule.onNodeWithTag("note_editor_body").performTextInput(body)
    waitForSaved()

    goBackToList()
  }

  private fun addTagThroughUi(name: String) {
    composeTestRule.onNodeWithTag("note_tag_input").performTextInput(name)
    composeTestRule.onNodeWithTag("note_tag_add").performClick()
    waitForCondition("tag $name attached") {
      tagInputText() == "" &&
        composeTestRule.onAllNodesWithTag("note_tag_chip").fetchSemanticsNodes().isNotEmpty() &&
        runBlocking { tagRepository().listAll().any { it.name.equals(name, ignoreCase = true) } }
    }
  }

  private fun filterChip(name: String) =
    composeTestRule.onNode(hasTestTag("tag_filter_chip") and hasText(name))

  private fun noteTitles(): Set<String> =
    composeTestRule
      .onAllNodesWithTag("note_card")
      .fetchSemanticsNodes()
      .mapNotNull { node ->
        node.config
          .getOrNull(SemanticsProperties.Text)
          ?.firstOrNull()
          ?.text
      }
      .toSet()

  private fun tagInputText(): String? =
    composeTestRule
      .onAllNodesWithTag("note_tag_input")
      .fetchSemanticsNodes()
      .firstOrNull()
      ?.config
      ?.getOrNull(SemanticsProperties.EditableText)
      ?.text

  private fun goBackToList() {
    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()
    waitForList()
  }

  private fun waitForList() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("notes_screen").fetchSemanticsNodes().isNotEmpty() &&
        (
          composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodesWithTag("notes_empty_title").fetchSemanticsNodes().isNotEmpty()
          )
    }
  }

  private fun waitForEditor() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_editor_screen").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForEditorTags() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_editor_screen").fetchSemanticsNodes().isNotEmpty() &&
        composeTestRule.onAllNodesWithTag("note_tag_input").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForSaved() {
    val saved = string(R.string.note_editor_saved)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_editor_save_status")
        .fetchSemanticsNodes()
        .any { node ->
          node.config.getOrNull(SemanticsProperties.Text)?.any { it.text == saved } == true
        }
    }
  }

  private fun waitForCondition(description: String, condition: () -> Boolean) {
    composeTestRule.waitUntil(timeoutMillis = 5_000, condition = condition)
  }
}
