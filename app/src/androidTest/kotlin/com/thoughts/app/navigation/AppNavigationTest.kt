package com.thoughts.app.navigation

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
import com.thoughts.app.R
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppNavigationTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  private val notesScreen = "notes_screen"
  private val transformScreen = "transform_screen"
  private val askAiScreen = "ask_ai_screen"
  private val settingsScreen = "settings_screen"
  private val noteEditorScreen = "note_editor_screen"
  private val transformPromptScreen = "transform_prompt_screen"

  private fun string(resId: Int): String = composeTestRule.activity.getString(resId)

  @Test
  fun launchLandsOnNotesWithThreeBottomDestinations() {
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
    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()
  }

  @Test
  fun settingsPushesFromNotesAndBackReturns() {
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
  fun newNotePushesEditorPlaceholderAndBackReturns() {
    composeTestRule.onNodeWithTag("notes_new_note").performClick()

    composeTestRule.onNodeWithTag(noteEditorScreen).assertIsDisplayed()

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
  }

  @Test
  fun continuePushesTransformPromptAndBackReturns() {
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithText(string(R.string.transform_continue)).performClick()

    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
  }

  @Test
  fun systemBackFromTransformRootReturnsToNotes() {
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()

    Espresso.pressBack()

    composeTestRule.onNodeWithTag(notesScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_notes").assertIsSelected()
  }

  @Test
  fun navigationStateSurvivesActivityRecreation() {
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithText(string(R.string.transform_continue)).performClick()
    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()

    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()

    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitForIdle()

    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").assertIsSelected()

    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformPromptScreen).assertIsDisplayed()
  }
}
