package com.thoughts.app.transform

import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.R
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledLlmPack
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import com.thoughts.app.settings.appQuantityString
import com.thoughts.app.settings.appString
import com.thoughts.app.settings.clearAppLanguage
import com.thoughts.app.settings.seedAppLanguage
import com.thoughts.app.waitForShell
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Destructive synthetic fixture: run only on an exclusively assigned disposable emulator. */
@RunWith(AndroidJUnit4::class)
class SummaryLanguageLifecycleTest {
  @get:Rule val rule = createSummaryComposeRule()

  @Before
  fun setUp() {
    clearLibrary()
    clearAiSetup()
    clearAppLanguage()
    DeviceSummaryGenerator.requests.clear()
    seedInstalledLlmPack()
  }

  @After
  fun tearDown() {
    clearAppLanguage()
    clearLibrary()
    clearAiSetup()
    DeviceSummaryGenerator.requests.clear()
  }

  @Test
  fun retainedEditedDraftSurvivesLanguageChangeAndRecreationThenNewSessionUsesSpanish() {
    val source = runBlocking {
      notesRepository().create(
        Note(
          title = "Retained source", bodyMarkdown = "Original source body",
          origin = NoteOrigin.USER, createdAt = 1_000L, updatedAt = 2_000L,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }
    rule.waitForShell()
    rule.onNodeWithTag("bottom_nav_transform").performClick()
    waitForTag("transform_note_row")
    rule.onNode(hasTestTag("transform_note_row") and hasText(source.title)).performClick()
    startSelectedSummary()
    waitForTag("summary_save")
    assertEquals("en", DeviceSummaryGenerator.requests.single().language)
    rule.onNodeWithTag("summary_preview").performTextReplacement("Reviewed English draft")

    // Persisted preference updates the existing route composition, not the retained VM session.
    seedAppLanguage(AppLanguage.SPANISH)
    rule.waitUntil(10_000) {
      rule.onAllNodes(hasTestTag("summary_save") and hasText(appString(R.string.summary_save, AppLanguage.SPANISH)))
        .fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("summary_preview").assertTextContains("Reviewed English draft")
    assertEquals(1, DeviceSummaryGenerator.requests.size)
    rule.activityRule.scenario.recreate()
    rule.waitForShell()
    waitForTag("summary_save")
    rule.onNodeWithTag("summary_preview").assertTextContains("Reviewed English draft")
    assertEquals(1, DeviceSummaryGenerator.requests.size)
    assertEquals("en", DeviceSummaryGenerator.requests.single().language)
    rule.onNodeWithTag("summary_save").performClick()
    waitForTag("summary_saved")
    runBlocking {
      val saved = notesRepository().listActive().single { it.origin == NoteOrigin.AI }
      assertEquals("Reviewed English draft", saved.bodyMarkdown)
      assertEquals(appQuantityString(R.plurals.generated_summary_title, 1, AppLanguage.ENGLISH), saved.title)
      val original = notesRepository().get(source.id)!!
      assertEquals(source.title, original.title)
      assertEquals(source.bodyMarkdown, original.bodyMarkdown)
      assertEquals(source.updatedAt, original.updatedAt)
      val sources = summaryAiRepository().sourcesForResult(saved.aiResultId!!)
      assertEquals(listOf(source.id), sources.map { it.noteId })
    }
    rule.onNodeWithTag("summary_done").performClick()
    waitForTag("transform_screen")
    // Existing selection is retained; opening a new entry reads the current Spanish setting.
    startSelectedSummary()
    waitForTag("summary_save")
    rule.waitUntil(10_000) { DeviceSummaryGenerator.requests.size == 2 }
    assertEquals(listOf("en", "es"), DeviceSummaryGenerator.requests.map { it.language })
    assertEquals(listOf(source.id), DeviceSummaryGenerator.requests.last().sources.map { it.noteId })
    rule.onNodeWithTag("summary_discard").performClick()
    waitForTag("transform_screen")
  }

  private fun startSelectedSummary() {
    rule.waitUntil(10_000) {
      rule.onAllNodes(hasTestTag("transform_action") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("transform_action").performClick()
  }

  private fun waitForTag(tag: String) {
    rule.waitUntil(10_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
  }
}