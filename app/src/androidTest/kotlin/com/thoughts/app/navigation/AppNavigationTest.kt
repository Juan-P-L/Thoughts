package com.thoughts.app.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.transform.createSummaryComposeRule
import com.thoughts.app.R
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledLlmPack
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import com.thoughts.app.waitForShell
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

  @get:Rule val composeTestRule = createSummaryComposeRule()

  @Before
  fun cleanBefore() {
    clearLibrary()
    clearAiSetup()
  }

  @After
  fun cleanAfter() {
    clearLibrary()
    clearAiSetup()
  }

  private val notesScreen = "notes_screen"
  private val transformScreen = "transform_screen"
  private val askAiScreen = "ask_ai_screen"
  private val settingsScreen = "settings_screen"
  private val noteEditorScreen = "note_editor_screen"
  private val transformPromptScreen = "transform_prompt_screen"

  private fun string(resId: Int, vararg args: Any): String =
    composeTestRule.activity.getString(resId, *args)

  @Test
  fun launchLandsOnNotesWithThreeBottomDestinations() {
    waitForNotesLoaded()
    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()
    composeTestRule.onNodeWithTag("bottom_nav_transform").assertIsNotSelected()
    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").assertIsNotSelected()
    composeTestRule.onNodeWithTag("bottom_nav_settings").assertDoesNotExist()
    composeTestRule.onNodeWithText(string(R.string.notes_empty_title)).assertIsDisplayed()
    composeTestRule.onNodeWithTag("notes_new_note").assertIsDisplayed()
  }

  @Test
  fun bottomBarSwitchesTopLevelDestinations() {
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_transform").assertIsSelected()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsNotSelected()
    composeTestRule.onNodeWithTag(notesScreen).assertDoesNotExist()

    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").assertIsSelected()
    composeTestRule.onNodeWithTag(transformScreen).assertDoesNotExist()

    composeTestRule.onNodeWithTag("bottom_nav_notes").performClick()
    waitForNotesLoaded()
    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()
  }

  @Test
  fun settingsPushesFromNotesAndBackReturns() {
    composeTestRule.waitForShell()
    composeTestRule
      .onNodeWithContentDescription(string(R.string.notes_open_settings))
      .performClick()

    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
  }

  @Test
  fun settingsDataSectionOffersBackupActions() {
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithContentDescription(string(R.string.notes_open_settings)).performClick()

    composeTestRule.onNodeWithTag("settings_list").performScrollToNode(hasText(string(R.string.backup_export)))
    composeTestRule.onNodeWithText(string(R.string.backup_export)).assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_list").performScrollToNode(hasText(string(R.string.backup_import)))
    composeTestRule.onNodeWithText(string(R.string.backup_import)).assertIsDisplayed()
  }

  @Test
  fun settingsAiSetupPushesAndBackReturnsToSettings() {
    waitForNotesLoaded()
    composeTestRule.onNodeWithContentDescription(string(R.string.notes_open_settings)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()

    composeTestRule.onNodeWithTag("settings_ai_setup").performScrollTo().performClick()
    composeTestRule.onNodeWithTag("ai_setup_screen").assertIsDisplayed()

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
  }

  @Test
  fun newNotePushesEditorAndBackReturns() {
    waitForNotesLoaded()
    composeTestRule.onNodeWithTag("notes_new_note").performClick()
    waitForEditor()

    composeTestRule.onNodeWithTag(noteEditorScreen).assertIsDisplayed()

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
  }

  @Test
  fun transformSelectionPushesPromptAndBackReturns() {
    seedNote("Nav note")
    seedInstalledLlmPack()
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    waitForTransformRows(1)
    composeTestRule
      .onNode(hasTestTag("transform_note_row") and hasText("Nav note"))
      .performClick()
    waitForTransformAction(1)
    composeTestRule.onNodeWithTag("transform_action").performClick()

    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transform_prompt_context").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transform_prompt_preset").assertIsDisplayed()

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transform_action").assertIsDisplayed()
  }

  @Test
  fun systemBackFromTransformRootReturnsToNotes() {
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()

    Espresso.pressBack()

    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()
  }

  @Test
  fun navigationStateSurvivesActivityRecreation() {
    seedNote("Nav note")
    seedInstalledLlmPack()
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    waitForTransformRows(1)
    composeTestRule
      .onNode(hasTestTag("transform_note_row") and hasText("Nav note"))
      .performClick()
    waitForTransformAction(1)
    composeTestRule.onNodeWithTag("transform_action").performClick()
    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()

    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").assertIsSelected()

    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("transform_prompt_context").assertIsDisplayed()
  }

  private fun waitForNotesLoaded() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(notesScreen).fetchSemanticsNodes().isNotEmpty() &&
        (
          composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodesWithText(string(R.string.notes_empty_title))
              .fetchSemanticsNodes().isNotEmpty()
          )
    }
  }

  private fun waitForEditor() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(noteEditorScreen).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForTransformRows(count: Int) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("transform_note_row").fetchSemanticsNodes().size == count
    }
  }

  private fun waitForTransformAction(selected: Int) {
    // The action stays disabled and shows the warming label until the handshake reaches Warm.
    val label = string(R.string.transform_action, selected)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(hasTestTag("transform_action") and hasText(label) and isEnabled())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
    composeTestRule.onNodeWithTag("transform_action").assertIsEnabled()
  }

  private fun seedNote(title: String) {
    runBlocking {
      notesRepository().create(
        Note(
          title = title,
          bodyMarkdown = "body",
          origin = NoteOrigin.USER,
          createdAt = 1_000,
          updatedAt = 1_000,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }
  }
}
