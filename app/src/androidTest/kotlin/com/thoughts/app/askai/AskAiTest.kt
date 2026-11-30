package com.thoughts.app.askai

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.espresso.Espresso
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledModelPacks
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.settings.clearAppLanguage
import com.thoughts.app.settings.seedAppLanguage
import com.thoughts.app.waitForShell
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AskAiTest {
  @get:Rule val rule = createAndroidComposeRule<AskTestActivity>()
  @Before fun before() {
    clearAiSetup(); clearAppLanguage(); DeviceAskGenerator.requests.clear(); DeviceAskGenerator.cancellations = 0
    DeviceAskGenerator.sources = emptyList()
    seedInstalledModelPacks(indexUsable = true)
  }
  @After fun after() {
    clearAppLanguage()
    DeviceAskGenerator.sources = emptyList()
    com.thoughts.app.notes.clearLibrary()
    clearAiSetup()
  }
  private fun open() {
    rule.waitForShell()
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
  @Test fun newExecutionUsesCurrentAppLanguageWithoutChangingActiveLanguage() {
    open(); seedAppLanguage(AppLanguage.ENGLISH); ask("Slow English"); waitAnswer()
    seedAppLanguage(AppLanguage.SPANISH)
    // The exchange that already started keeps its snapshot, even though the UI is now Spanish.
    assertEquals("en", DeviceAskGenerator.requests.single().language)
    rule.onNodeWithTag("ask_stop").performClick()
    ask("Spanish"); waitAnswer()
    assertEquals(listOf("en", "es"), DeviceAskGenerator.requests.map { it.language })
    seedAppLanguage(AppLanguage.ENGLISH); ask("English"); waitAnswer()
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
  private fun seedSource(): com.thoughts.app.domain.model.Note = kotlinx.coroutines.runBlocking {
    com.thoughts.app.notes.notesRepository().create(com.thoughts.app.domain.model.Note(
      title = "Launch source", bodyMarkdown = "The launch review is on Friday.",
      origin = com.thoughts.app.domain.model.NoteOrigin.USER, createdAt = 1, updatedAt = 1,
      indexState = com.thoughts.app.domain.model.IndexState.NOT_INDEXED))
  }
  private fun withSource(note: com.thoughts.app.domain.model.Note) {
    DeviceAskGenerator.sources = listOf(com.thoughts.app.domain.ai.AskSource(note.id, note.title, listOf(17), note.bodyMarkdown))
  }
  @Test fun sourcesStartCollapsedExpandSurviveRecreationAndOpenCurrentNote() {
    val note = seedSource(); withSource(note); open(); ask("Source question"); waitAnswer()
    rule.onNodeWithTag("ask_sources").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("ask_source_${note.id}").assertDoesNotExist()
    rule.onNodeWithTag("ask_sources").performClick()
    rule.onNodeWithTag("ask_source_${note.id}").performScrollTo().assertIsDisplayed()
    rule.activityRule.scenario.recreate()
    rule.onNodeWithTag("ask_source_${note.id}").performScrollTo().assertIsDisplayed().performClick()
    rule.onNodeWithTag("note_editor_screen").assertIsDisplayed()
    Espresso.pressBack()
    // Back dispatch/route transitions are asynchronous; negative message assertions alone can
    // pass while the editor is still visible. Wait for the actual Ask destination first.
    rule.waitUntil(10_000) { rule.onAllNodesWithTag("ask_send").fetchSemanticsNodes().isNotEmpty() }
    empty(); rule.onNodeWithTag("ask_sources").assertDoesNotExist()
  }
  @Test fun deletedSourceShowsUnavailableWithoutNavigatingOrCreatingANote() {
    val note = seedSource(); withSource(note); open(); ask("Source question"); waitAnswer()
    kotlinx.coroutines.runBlocking { com.thoughts.app.notes.notesRepository().softDelete(note.id, 2) }
    rule.onNodeWithTag("ask_sources").performScrollTo().performClick()
    rule.onNodeWithTag("ask_source_${note.id}").performScrollTo().performClick()
    rule.onNodeWithTag("ask_source_unavailable").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("ask_ai_screen").assertIsDisplayed()
    assertTrue(kotlinx.coroutines.runBlocking { com.thoughts.app.notes.notesRepository().listActive().isEmpty() })
    rule.onNodeWithTag("ask_clear").performClick(); rule.onNodeWithTag("ask_source_unavailable").assertDoesNotExist()
  }

}
