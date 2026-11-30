package com.thoughts.app.ai

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
import com.thoughts.app.R
import com.thoughts.app.waitForShell
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AiSetupTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

  @Before
  fun cleanBefore() {
    clearAiSetup()
  }

  @After
  fun cleanAfter() {
    clearAiSetup()
  }

  private val notesScreen = "notes_screen"
  private val settingsScreen = "settings_screen"
  private val aiSetupScreen = "ai_setup_screen"
  private val transformScreen = "transform_screen"
  private val askAiScreen = "ask_ai_screen"

  private fun string(resId: Int, vararg args: Any): String =
    composeTestRule.activity.getString(resId, *args)

  @Test
  fun notesOnlyStateShowsSetupAndBlocksAi() {
    openSetupFromSettings()

    composeTestRule.onNodeWithText(string(R.string.ai_setup_state_notes_only)).assertExists()
    composeTestRule.onNodeWithTag("ai_setup_model_llm").assertExists()
    composeTestRule.onNodeWithTag("ai_setup_model_embedding").assertExists()
    waitForText(string(R.string.ai_setup_model_not_downloaded))

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    waitForNotes()

    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_gate_transform").assertIsDisplayed()
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()

    composeTestRule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    composeTestRule.onNodeWithTag(askAiScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_gate_ask").assertIsDisplayed()
  }

  @Test
  fun licenseMustBeAcceptedBeforeDownload() {
    openSetupFromSettings()

    composeTestRule.onNodeWithText(string(R.string.ai_setup_license_notice)).assertExists()
    composeTestRule.onNodeWithText(string(R.string.ai_setup_license_link)).assertExists()
    composeTestRule.onNodeWithTag("ai_setup_license_required").assertExists()
    composeTestRule.onNodeWithTag("ai_setup_download").assertIsNotEnabled()

    composeTestRule.onNodeWithTag("ai_setup_license_checkbox").performScrollTo().performClick()

    composeTestRule.onNodeWithTag("ai_setup_license_required").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ai_setup_download").assertIsEnabled()
    // Deliberately never taps the enabled download action: instrumented tests must not download.
  }

  @Test
  fun acceptanceIsRememberedAcrossScreens() {
    acceptGemmaTerms()
    openSetupFromSettings()
    waitForTag("ai_setup_license_accepted")

    composeTestRule.onNodeWithTag("ai_setup_license_accepted").assertExists()
    composeTestRule.onNodeWithTag("ai_setup_license_checkbox").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ai_setup_download").assertIsEnabled()

    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_ai_setup").performScrollTo().performClick()
    composeTestRule.onNodeWithTag(aiSetupScreen).assertIsDisplayed()

    composeTestRule.onNodeWithTag("ai_setup_license_accepted").assertExists()
    composeTestRule.onNodeWithTag("ai_setup_license_checkbox").assertDoesNotExist()
    composeTestRule.onNodeWithTag("ai_setup_download").assertIsEnabled()
  }

  @Test
  fun installedPacksShowDegradedAndReadyStates() {
    seedInstalledModelPacks(indexUsable = false)
    openSetupFromSettings()

    waitForText(string(R.string.ai_setup_state_degraded))
    composeTestRule.onNodeWithTag("ai_setup_capability_transform").assertExists()
    composeTestRule.onNodeWithTag("ai_setup_capability_ask").assertExists()
    composeTestRule.onNodeWithText(string(R.string.ai_setup_capability_ready)).assertExists()
    composeTestRule.onNodeWithText(string(R.string.ai_setup_blocker_index)).assertExists()

    seedUsableIndexManifest()

    waitForText(string(R.string.ai_setup_state_ready))
  }

  @Test
  fun settingsOpensSetupAndBackReturns() {
    openSetupFromSettings()

    composeTestRule.onNodeWithTag(aiSetupScreen).assertIsDisplayed()
    composeTestRule.onNodeWithContentDescription(string(R.string.action_back)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()
  }

  @Test
  fun transformGateOpensSetupAndBackReturns() {
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_gate_transform").assertIsDisplayed()

    composeTestRule.onNodeWithTag("ai_gate_setup").performClick()
    composeTestRule.onNodeWithTag(aiSetupScreen).assertIsDisplayed()
    Espresso.pressBack()
    composeTestRule.onNodeWithTag(transformScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("ai_gate_transform").assertIsDisplayed()
  }

  private fun openSetupFromSettings() {
    waitForNotes()
    composeTestRule.onNodeWithContentDescription(string(R.string.notes_open_settings)).performClick()
    composeTestRule.onNodeWithTag(settingsScreen).assertIsDisplayed()
    composeTestRule.onNodeWithTag("settings_ai_setup").performScrollTo().performClick()
    composeTestRule.onNodeWithTag(aiSetupScreen).assertIsDisplayed()
  }

  private fun waitForNotes() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(notesScreen).fetchSemanticsNodes().isNotEmpty() &&
        (
          composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodesWithText(string(R.string.notes_empty_title))
              .fetchSemanticsNodes().isNotEmpty()
          )
    }
  }

  private fun waitForText(text: String) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForTag(tag: String) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
  }
}
