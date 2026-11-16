package com.thoughts.app.askai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledModelPacks
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AskAiTest {
  @get:Rule val rule = createAndroidComposeRule<AskTestActivity>()
  @Before fun before() {
    clearAiSetup(); DeviceAskGenerator.requests.clear(); DeviceAskGenerator.cancellations = 0
    rule.runOnIdle { DeviceAskGenerator.language = null }
    seedInstalledModelPacks(indexUsable = true)
  }
  @After fun after() {
    rule.runOnIdle { DeviceAskGenerator.language = null }
    clearAiSetup()
  }
  private fun open() {
    rule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("ask_input") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
  }
  private fun ask(text: String) {
    rule.onNodeWithTag("ask_input").performTextReplacement(text)
    rule.waitUntil(10_000) { rule.onAllNodes(hasTestTag("ask_send") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("ask_send").performClick()
    // IME animations are asynchronous; Back must exercise navigation after the composer releases it.
    rule.waitUntil(10_000) {
      ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
        ?.isVisible(WindowInsetsCompat.Type.ime()) == false
    }
  }
  private fun waitAnswer() = rule.waitUntil(10_000) { rule.onAllNodesWithTag("ask_answer").fetchSemanticsNodes().isNotEmpty() }
  private fun empty() {
    rule.onNodeWithTag("ask_question").assertDoesNotExist()
    rule.onNodeWithTag("ask_answer").assertDoesNotExist()
    rule.onNodeWithTag("ask_send").assertIsNotEnabled()
  }

  @Test fun streamsAndStopDiscardsPartial() {
    open(); ask("Slow question"); waitAnswer()
    rule.onNodeWithTag("ask_answer").assertTextContains("Partial test answer")
    rule.onNodeWithTag("ask_progress").assertIsDisplayed()
    rule.onNodeWithTag("ask_stop").assertIsDisplayed().performClick()
    rule.onNodeWithTag("ask_answer").assertDoesNotExist()
    rule.onNodeWithTag("ask_question").assertTextContains("Slow question")
    rule.onNodeWithTag("ask_stop").assertDoesNotExist()
    rule.waitUntil { DeviceAskGenerator.cancellations == 1 }
  }
  @Test fun secondQuestionReplacesExchangeAndClearResetsAnsweredAndRunning() {
    open(); ask("First"); waitAnswer(); ask("Second"); waitAnswer()
    rule.onNodeWithTag("ask_question").assertTextContains("Second")
    rule.onNodeWithTag("ask_answer").assertTextContains("Test answer: Second", substring = true)
    rule.onNodeWithTag("ask_clear").performClick(); empty()
    ask("Slow request"); waitAnswer(); rule.onNodeWithTag("ask_clear").performClick(); empty()
  }
  @Test fun tabExitDiscardsRunningAndBackDiscardsAnswered() {
    open(); ask("Slow request"); waitAnswer()
    rule.onNodeWithTag("bottom_nav_notes").performClick(); open(); empty()
    ask("Answer me"); waitAnswer(); Espresso.pressBack(); open(); empty()
  }
  @Test fun reselectKeepsSessionAndRecreationKeepsOneActiveRequest() {
    open(); ask("Slow retained"); waitAnswer()
    rule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    rule.onNodeWithTag("ask_question").assertTextContains("Slow retained")
    rule.activityRule.scenario.recreate(); waitAnswer()
    rule.onNodeWithTag("ask_question").assertTextContains("Slow retained")
    assertEquals(1, DeviceAskGenerator.requests.size)
    rule.onNodeWithTag("ask_stop").performClick()
  }
  @Test fun setupExitClearsEvenWhenAskEntryIsRetained() {
    open(); ask("Slow request"); waitAnswer(); clearAiSetup()
    rule.waitUntil(10_000) { rule.onAllNodesWithTag("ai_gate_ask").fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("ai_gate_setup").performScrollTo().performClick()
    rule.onNodeWithTag("ai_setup_screen").assertIsDisplayed()
    Espresso.pressBack(); empty()
  }
  @Test fun newExecutionUsesCurrentConfigurationWithoutChangingActiveLanguage() {
    open(); rule.runOnIdle { DeviceAskGenerator.language = "en" }; ask("Slow English"); waitAnswer()
    rule.runOnIdle { DeviceAskGenerator.language = "es" }
    assertEquals("en", DeviceAskGenerator.requests.single().language)
    rule.onNodeWithTag("ask_stop").performClick(); ask("Spanish"); waitAnswer()
    assertEquals(listOf("en", "es"), DeviceAskGenerator.requests.map { it.language })
    rule.runOnIdle { DeviceAskGenerator.language = "en" }; ask("English"); waitAnswer()
    assertEquals(listOf("en", "es", "en"), DeviceAskGenerator.requests.map { it.language })
  }
  @Test fun blockedAndBlankCannotStartRequest() {
    open(); rule.onNodeWithTag("ask_send").assertIsNotEnabled()
    rule.onNodeWithTag("ask_input").performTextReplacement("   ")
    rule.onNodeWithTag("ask_send").assertIsNotEnabled()
    clearAiSetup(); rule.waitUntil(10_000) { rule.onAllNodesWithTag("ai_gate_ask").fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("ask_input").performTextReplacement("Blocked")
    rule.onNodeWithTag("ask_send").assertIsNotEnabled(); assertTrue(DeviceAskGenerator.requests.isEmpty())
  }
}
