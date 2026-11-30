package com.thoughts.app.recovery

import androidx.compose.ui.test.*
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.R
import com.thoughts.app.settings.DeviceLibraryReindexer
import com.thoughts.app.transform.createSummaryComposeRule
import com.thoughts.app.waitForShell
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Uses only the debug manual-run port; never clears or edits the user's library. */
@RunWith(AndroidJUnit4::class)
class RecoverySettingsTest {
  @get:Rule val rule = createSummaryComposeRule()
  @Test fun notesAndSettingsRemainReachableAndReindexCanBeCancelled() {
    DeviceLibraryReindexer.reset()
    try {
      rule.waitForShell()
      rule.onNodeWithTag("notes_screen").assertIsDisplayed()
      rule.onNodeWithContentDescription(rule.activity.getString(R.string.notes_open_settings)).performClick()
      rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_index_start"))
      rule.onNodeWithTag("settings_index_start").performClick()
      rule.onNodeWithTag("settings_index_cancel").performScrollTo().assertIsDisplayed().performClick()
      rule.onNodeWithTag("settings_index_start").performScrollTo().assertIsDisplayed()
      rule.onNodeWithContentDescription(rule.activity.getString(R.string.action_back)).performClick()
      rule.onNodeWithTag("notes_screen").assertIsDisplayed()
    } finally { DeviceLibraryReindexer.reset() }
  }
}
