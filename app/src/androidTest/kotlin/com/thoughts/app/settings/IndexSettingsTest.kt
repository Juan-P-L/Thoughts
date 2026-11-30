package com.thoughts.app.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.R
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.transform.createSummaryComposeRule
import com.thoughts.app.waitForShell
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class IndexSettingsTest {
  @get:Rule val rule = createSummaryComposeRule()
  @Before fun setup() { clearLibrary(); clearAiSetup(); DeviceLibraryReindexer.reset() }
  @After fun cleanup() { DeviceLibraryReindexer.reset(); clearLibrary(); clearAiSetup() }
  private fun text(id: Int) = rule.activity.getString(id)
  private fun open() {
    rule.waitForShell()
    rule.onNodeWithContentDescription(text(R.string.notes_open_settings)).performClick()
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_index_start"))
    rule.waitForIdle()
  }
  @Test fun startCancelRetryCompletionAndBackupExclusion() {
    open()
    rule.onNodeWithTag("settings_index_start").performClick()
    rule.onNodeWithTag("settings_index_cancel").performScrollTo().assertIsDisplayed()
    rule.runOnIdle { check(DeviceLibraryReindexer.starts == 1) }
    rule.onNodeWithTag("settings_list").performScrollToNode(hasText(text(R.string.backup_export)))
    rule.onNodeWithText(text(R.string.backup_export)).assertIsNotEnabled()
    rule.onNodeWithTag("settings_list").performScrollToNode(hasText(text(R.string.backup_import)))
    rule.onNodeWithText(text(R.string.backup_import)).assertIsNotEnabled()
    rule.onNodeWithTag("settings_index_cancel").performScrollTo().performClick()
    rule.onNodeWithTag("settings_index_status").assertTextContains(text(R.string.settings_index_cancelled))
    rule.onNodeWithTag("settings_index_start").performClick()
    rule.runOnIdle { DeviceLibraryReindexer.failed() }
    rule.onNodeWithTag("settings_index_start").performScrollTo().performClick()
    rule.runOnIdle { DeviceLibraryReindexer.completed() }
    rule.onNodeWithTag("settings_index_progress").assertTextContains(rule.activity.getString(R.string.settings_index_progress, 3, 3, 3, 0, 0))
    rule.onNodeWithTag("settings_index_start").assertIsDisplayed()
  }

  @Test fun rotationAndLeavingSettingsKeepSameRunWhileSetupAndBackRemainAvailable() {
    open(); rule.onNodeWithTag("settings_index_start").performClick()
    rule.activityRule.scenario.recreate()
    rule.onNodeWithTag("settings_index_cancel").performScrollTo().assertIsDisplayed()
    rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
    rule.onNodeWithContentDescription(text(R.string.notes_open_settings)).performClick()
    rule.onNodeWithTag("settings_index_cancel").performScrollTo().assertIsDisplayed()
    rule.runOnIdle { check(DeviceLibraryReindexer.starts == 1) }
    rule.onNodeWithTag("settings_ai_setup").performScrollTo().performClick()
    rule.onNodeWithTag("ai_setup_screen").assertIsDisplayed()
    rule.onNodeWithContentDescription(text(R.string.action_back)).performClick()
    rule.onNodeWithTag("settings_index_cancel").performScrollTo().performClick()
  }
}
