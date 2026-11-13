package com.thoughts.app.transform

import android.content.res.Configuration
import java.util.Locale
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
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
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Real navigation/route with scoped resources and request capture; never loads a model. */
@RunWith(AndroidJUnit4::class)
class SummaryLanguageTest {
  @get:Rule val rule = createSummaryComposeRule()
  private lateinit var originalProcessLocale: Locale

  @Before
  fun before() {
    originalProcessLocale = Locale.getDefault()
    clearLibrary()
    clearAiSetup()
    seedInstalledLlmPack()
    seed("Alpha", "Original Alpha body")
  }

  @After
  fun after() {
    try {
      rule.runOnIdle { rule.activity.setTestLanguage(null) }
      assertEquals(originalProcessLocale, Locale.getDefault())
    } finally {
      clearLibrary()
      clearAiSetup()
    }
  }

  @Test fun stoppedRetryUsesRenderedLocaleInBothDirections() = retryBothDirections(failed = false)
  @Test fun failedRetryUsesRenderedLocaleInBothDirections() = retryBothDirections(failed = true)

  private fun retryBothDirections(failed: Boolean) {
    for ((index, pair) in listOf("en" to "es", "es" to "en").withIndex()) {
      val (initial, next) = pair
      language(initial)
      outcome(if (failed) SummaryTestOutcome.FAILED else SummaryTestOutcome.PAUSED)
      openSummary()
      waitRequests(index * 2 + 1)
      assertEquals(initial, requests().last().language)
      if (!failed) {
        waitFor("summary_stop")
        rule.onNodeWithTag("summary_stop").performClick()
      }
      waitFor("summary_retry")
      language(next)
      rule.onNodeWithTag("summary_retry").assertTextEquals(localized(next, R.string.summary_retry))
      rule.activityRule.scenario.recreate()
      rule.waitForIdle()
      assertEquals(index * 2 + 1, requests().size)
      rule.onNodeWithTag("summary_retry").assertTextEquals(localized(next, R.string.summary_retry))
      outcome(SummaryTestOutcome.NORMAL)
      rule.onNodeWithTag("summary_retry").performClick()
      waitRequests(index * 2 + 2)
      waitFor("summary_save")
      assertEquals(next, requests().last().language)
      assertEquals("Original Alpha body", requests().last().sources.single().bodyMarkdown)
      // Repeated valid prose across languages is allowed; capture proves a new invocation.
      rule.onNodeWithTag("summary_preview").assertTextContains(TEST_SUMMARY_MARKDOWN)
      rule.onNodeWithTag("summary_discard").performClick()
    }
    assertEquals(listOf("en", "es", "es", "en"), requests().map { it.language })
    runBlocking { assertEquals(1, notesRepository().listActive().size) }
  }

  @Test
  fun newEntriesUseCurrentRenderedLocaleInBothDirections() {
    for ((index, current) in listOf("en", "es", "en").withIndex()) {
      language(current)
      openSummary()
      waitRequests(index + 1)
      waitFor("summary_save")
      rule.onNodeWithTag("summary_save").assertTextEquals(localized(current, R.string.summary_save))
      assertEquals(current, requests().last().language)
      rule.onNodeWithTag("summary_discard").performClick()
    }
    assertEquals(listOf("en", "es", "en"), requests().map { it.language })
  }

  @Test
  fun runningSectionsSurviveLocaleChangeAndRecreationWithoutAnotherInvocation() {
    seed("Beta", "Original Beta body")
    for ((index, pair) in listOf("en" to "es", "es" to "en").withIndex()) {
      language(pair.first)
      outcome(SummaryTestOutcome.PAUSED)
      openSummary(multiple = true)
      waitRequests(index + 1)
      val captured = requests().last()
      val headings = captured.sources.mapIndexed { sourceIndex, source -> "## ${sourceIndex + 1}. ${source.title}" }
      waitFor("summary_stop")
      rule.waitUntil(5_000) {
        headings.all { heading -> runCatching { rule.onNodeWithTag("summary_preview").assertTextContains(heading, substring = true) }.isSuccess }
      }
      language(pair.second)
      rule.onNodeWithTag("summary_stop").assertTextEquals(localized(pair.second, R.string.summary_stop))
      rule.activityRule.scenario.recreate()
      rule.waitForIdle()
      headings.forEach { rule.onNodeWithTag("summary_preview").assertTextContains(it, substring = true) }
      assertEquals(index + 1, requests().size)
      assertEquals(pair.first, captured.language)
      assertEquals(mapOf("Alpha" to "Original Alpha body", "Beta" to "Original Beta body"), captured.sources.associate { it.title to it.bodyMarkdown })
      rule.onNodeWithTag("summary_stop").performClick()
      waitFor("summary_retry")
      rule.onNodeWithTag("summary_discard").performClick()
    }
  }

  @Test
  fun completedEditedDraftKeepsExecutionTitleAndProvenanceAfterLocaleRecreation() {
    for ((index, pair) in listOf("en" to "es", "es" to "en").withIndex()) {
      language(pair.first)
      val originalTitle = localizedTitle(pair.first)
      openSummary()
      waitRequests(index + 1)
      waitFor("summary_save")
      val edited = "Edited original draft $index"
      rule.onNodeWithTag("summary_preview").performTextReplacement(edited)
      language(pair.second)
      rule.onNodeWithTag("summary_save").assertTextEquals(localized(pair.second, R.string.summary_save))
      rule.activityRule.scenario.recreate()
      rule.waitForIdle()
      assertEquals(index + 1, requests().size)
      rule.onNodeWithTag("summary_preview").assertTextContains(edited)
      rule.onNodeWithTag("summary_save").performClick()
      waitFor("summary_saved")
      runBlocking {
        val saved = notesRepository().listActive().single { it.bodyMarkdown == edited }
        assertEquals(originalTitle, saved.title)
        val result = summaryAiRepository().getResult(saved.aiResultId!!)!!
        val sources = summaryAiRepository().sourcesForResult(result.id)
        assertEquals(listOf(requests().last().sources.single().noteId), sources.map { it.noteId })
        assertEquals(listOf("Alpha"), sources.map { it.noteTitleSnapshot })
      }
      rule.onNodeWithTag("summary_done").performClick()
    }
  }

  private fun language(value: String) {
    rule.runOnIdle { rule.activity.setTestLanguage(value) }
    rule.waitForIdle()
  }
  private fun outcome(value: SummaryTestOutcome) {
    rule.runOnIdle { rule.activity.summaryController.outcome = value }
  }
  private fun requests() = rule.activity.summaryController.requests.toList()
  private fun waitRequests(count: Int) = rule.waitUntil(5_000) { requests().size == count }
  private fun waitFor(tag: String) = rule.waitUntil(5_000) {
    rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
  }
  private fun localizedContext(language: String) = rule.activity.createConfigurationContext(
    Configuration(rule.activity.resources.configuration).apply { setLocale(Locale.forLanguageTag(language)) },
  )
  private fun localized(language: String, id: Int) = localizedContext(language).getString(id)
  private fun localizedTitle(language: String) = localizedContext(language).resources.getQuantityString(
    R.plurals.generated_summary_title, 1, 1,
  )
  private fun openSummary(multiple: Boolean = false) {
    rule.onNodeWithTag("bottom_nav_transform").performClick()
    rule.waitUntil(5_000) { rule.onAllNodesWithTag("transform_note_row").fetchSemanticsNodes().isNotEmpty() }
    rule.onNodeWithTag("transform_deselect_all").performClick()
    rule.onNode(hasTestTag("transform_note_row") and hasText("Alpha")).performClick()
    if (multiple) rule.onNode(hasTestTag("transform_note_row") and hasText("Beta")).performClick()
    rule.waitUntil(5_000) {
      rule.onAllNodes(hasTestTag("transform_action") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("transform_action").performClick()
    waitFor("transform_prompt_screen")
  }
  private fun seed(title: String, body: String) = runBlocking {
    notesRepository().create(Note(title = title, bodyMarkdown = body, origin = NoteOrigin.USER,
      createdAt = 1_000, updatedAt = 1_000, indexState = IndexState.NOT_INDEXED))
  }
}
