package com.thoughts.app.ui.placeholder

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.thoughts.app.R
import com.thoughts.app.ui.theme.ThoughtsTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaceholderScreenTest {

  @get:Rule val composeTestRule = createComposeRule()

  @Test
  fun placeholderShowsAppNameAndHeadline() {
    // Resolve the expected copy from resources so the test does not depend on the device locale.
    val context = InstrumentationRegistry.getInstrumentation().targetContext

    composeTestRule.setContent { ThoughtsTheme { PlaceholderScreen() } }

    composeTestRule.onNodeWithText(context.getString(R.string.app_name)).assertExists()
    composeTestRule.onNodeWithText(context.getString(R.string.placeholder_title)).assertExists()
  }
}
