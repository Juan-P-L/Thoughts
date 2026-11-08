package com.thoughts.app.notes

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
import com.thoughts.app.R
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoteEditorCrudTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Before
  fun cleanBefore() {
    clearLibrary()
  }

  @After
  fun cleanAfter() {
    clearLibrary()
  }

  private fun string(resId: Int): String = composeTestRule.activity.getString(resId)

  @Test
  fun createsAndEditsNote() {
    createNoteThroughUi(title = "Groceries", body = "Milk and eggs")
    composeTestRule.onNodeWithText("Groceries").assertIsDisplayed()

    composeTestRule.onNodeWithTag("note_card").performClick()
    waitForEditor()
    composeTestRule.onNodeWithTag("note_editor_title").assert(hasText("Groceries"))

    composeTestRule.onNodeWithTag("note_editor_title").performTextReplacement("Groceries updated")
    composeTestRule.onNodeWithTag("note_editor_body").performTextReplacement("Milk and eggs")
    waitForSaved()

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    waitForList()

    composeTestRule.onNodeWithText("Groceries updated").assertIsDisplayed()
    composeTestRule.onNodeWithText("Milk and eggs").assertIsDisplayed()
  }

  @Test
  fun noteSurvivesActivityRelaunch() {
    createNoteThroughUi(title = "Persisted note", body = "Still here")
    composeTestRule.onNodeWithText("Persisted note").assertIsDisplayed()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitForIdle()
    waitForList()

    composeTestRule.onNodeWithText("Persisted note").assertIsDisplayed()
  }

  @Test
  fun deleteUndoRestoresAndExpiryPurges() {
    val noteId = createNoteThroughUi(title = "Delete me", body = "Temporary")

    composeTestRule.onNodeWithTag("note_delete").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isEmpty()
    }
    composeTestRule.onNodeWithText(string(R.string.note_undo)).assertIsDisplayed()
    assertNotNull(runBlocking { notesRepository().get(noteId) })

    composeTestRule.onNodeWithText(string(R.string.note_undo)).performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithText("Delete me").assertIsDisplayed()

    composeTestRule.onNodeWithTag("note_delete").performClick()
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isEmpty()
    }

    composeTestRule.waitUntil(timeoutMillis = 8_000) {
      runBlocking { notesRepository().get(noteId) == null }
    }
    assertNull(runBlocking { notesRepository().get(noteId) })
    composeTestRule.waitUntil(timeoutMillis = 3_000) {
      composeTestRule.onAllNodesWithText(string(R.string.note_undo)).fetchSemanticsNodes().isEmpty()
    }
  }

  private fun createNoteThroughUi(title: String, body: String): Long {
    waitForList()
    composeTestRule.onNodeWithTag("notes_new_note").performClick()
    waitForEditor()

    composeTestRule.onNodeWithTag("note_editor_title").performClick()
    composeTestRule.onNodeWithTag("note_editor_title").performTextInput(title)
    composeTestRule.onNodeWithTag("note_editor_body").performClick()
    composeTestRule.onNodeWithTag("note_editor_body").performTextInput(body)
    waitForSaved()

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    waitForList()

    return runBlocking {
      notesRepository().listActive().first { it.title == title }.id
    }
  }

  private fun waitForEditor() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("note_editor_screen").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForList() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("notes_screen").fetchSemanticsNodes().isNotEmpty() &&
        (
          composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodesWithText(string(R.string.notes_empty_title))
              .fetchSemanticsNodes().isNotEmpty()
          )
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
}
