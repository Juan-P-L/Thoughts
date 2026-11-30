package com.thoughts.app.transform

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledLlmPack
import com.thoughts.app.R
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.model.Tag
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.noteTagRepository
import com.thoughts.app.notes.notesRepository
import com.thoughts.app.notes.tagRepository
import com.thoughts.app.waitForShell
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransformSelectionTest {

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

  private fun string(resId: Int, vararg args: Any): String =
    composeTestRule.activity.getString(resId, *args)

  private fun quantityString(resId: Int, quantity: Int): String =
    composeTestRule.activity.resources.getQuantityString(resId, quantity, quantity)

  @Test
  fun selectsDeselectsAndSelectsAllNotes() {
    seedNote("A", 3_000)
    seedNote("B", 2_000)
    seedNote("C", 1_000)
    openTransform()
    waitForRows(3)

    assertCount(0)
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()

    row("A").performClick()
    row("B").performClick()
    waitForCount(2)
    row("A").assertIsOn()
    row("B").assertIsOn()
    row("C").assertIsOff()
    composeTestRule
      .onNodeWithTag("transform_action")
      .assertTextEquals(string(R.string.transform_action, 2))

    row("A").performClick()
    waitForCount(1)
    row("A").assertIsOff()
    composeTestRule
      .onNodeWithTag("transform_action")
      .assertTextEquals(string(R.string.transform_action, 1))

    composeTestRule.onNodeWithTag("transform_deselect_all").performClick()
    waitForCount(0)
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()

    composeTestRule.onNodeWithTag("transform_select_all").performClick()
    waitForCount(3)
    row("A").assertIsOn()
    row("B").assertIsOn()
    row("C").assertIsOn()
    composeTestRule
      .onNodeWithTag("transform_action")
      .assertTextEquals(string(R.string.transform_action, 3))

    composeTestRule.onNodeWithTag("transform_deselect_all").performClick()
    waitForCount(0)
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()
  }

  @Test
  fun deferredControlsAreAbsent() {
    seedNote("A", 2_000)
    openTransform()
    waitForRows(1)
    assertNoDeferredControls()
  }

  @Test
  fun summarizeOpensPromptAndBackPreservesSelection() {
    seedNote("A", 3_000)
    seedNote("C", 1_000)
    seedInstalledLlmPack()
    openTransform()
    waitForRows(2)

    row("A").performClick()
    row("C").performClick()
    waitForCount(2)
    waitForActionEnabled(2)

    composeTestRule.onNodeWithTag("transform_action").performClick()
    waitForPrompt()

    composeTestRule.onNodeWithTag("transform_prompt_screen").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("transform_prompt_context")
      .assertTextEquals(quantityString(R.plurals.transform_selected_count, 2))
    composeTestRule
      .onNodeWithTag("transform_prompt_preset")
      .assertTextEquals(string(R.string.transform_prompt_preset, string(R.string.transform_preset_summarize)))

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("transform_action")
      .assertTextEquals(string(R.string.transform_action, 2))
    row("A").assertIsOn()
    row("C").assertIsOn()
  }

  @Test
  fun emptyLibraryHasNoDeferredControlsAndDisablesTheAction() {
    openTransform()

    waitForEmptyState()
    composeTestRule.onNodeWithTag("transform_empty_title").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("transform_empty_title")
      .assertTextEquals(string(R.string.transform_empty_title))
    composeTestRule.onNodeWithTag("transform_loading").assertDoesNotExist()
    assertCount(0)
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()
    composeTestRule.onNodeWithTag("transform_action").assertTextEquals(string(R.string.transform_action, 0))

    assertNoDeferredControls()
  }

  @Test
  fun transformSelectionIsIndependentOfNotesFilters() {
    val work = seedTag("Work")
    val a = seedNote("A", 2_000)
    seedNote("B", 1_000)
    runBlocking { noteTagRepository().add(a.id, work.id, 1_000) }

    waitForNotes()
    composeTestRule.onNode(hasTestTag("tag_filter_chip") and hasText("Work")).performClick()
    waitForNotesCondition { noteCardTitles() == setOf("A") }
    composeTestRule.onAllNodesWithText("B").assertCountEquals(0)

    openTransform()
    waitForRows(2)
    row("A").assertIsDisplayed()
    row("B").assertIsDisplayed()

    composeTestRule.onNodeWithTag("bottom_nav_notes").performClick()
    waitForNotes()
    composeTestRule.onNode(hasTestTag("tag_filter_chip") and hasText("Work")).assertIsSelected()
    waitForNotesCondition { noteCardTitles() == setOf("A") }
    composeTestRule.onAllNodesWithText("B").assertCountEquals(0)
  }

  @Test
  fun selectedNoteDeletedElsewhereIsPrunedFromTheCount() {
    val a = seedNote("A", 2_000)
    seedNote("B", 1_000)
    openTransform()
    waitForRows(2)

    row("A").performClick()
    waitForCount(1)

    runBlocking { notesRepository().softDelete(a.id, deletedAt = 5_000) }
    waitForRows(1)
    waitForCount(0)
    composeTestRule.onNodeWithTag("transform_action").assertIsNotEnabled()
    composeTestRule.onAllNodes(hasTestTag("transform_note_row") and hasText("A")).assertCountEquals(0)
    row("B").assertIsDisplayed()
  }

  @Test
  fun editedSummarySavesAsGeneratedNote() {
    val source = seedNote("Save source", 2_000)
    openSummary("Save source")
    waitForSummaryComplete()
    composeTestRule.onNodeWithTag("summary_preview").performTextReplacement("Edited draft")
    composeTestRule.onNodeWithTag("summary_save").performClick()
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithTag("summary_saved").fetchSemanticsNodes().isNotEmpty()
    }
    runBlocking {
      val generated = notesRepository().listActive().single { it.origin == NoteOrigin.AI }
      assertEquals("Edited draft", generated.bodyMarkdown)
      assertTrue(generated.aiResultId != null)
      val sources = summaryAiRepository().sourcesForResult(generated.aiResultId!!)
      assertEquals(listOf(source.id), sources.map { it.noteId })
    }
  }

  @Test
  fun sectionedSummaryEditsAndSavesEverySourceInOrder() {
    val first = seedNote("Travel", 3_000)
    val second = seedNote("Garden", 2_000)
    openAllSummaries(2)
    val expected =
      "## 1. Travel\n\n- Deterministic device-test source 1.\n\n" +
        "## 2. Garden\n\n- Deterministic device-test source 2."
    waitForSummaryComplete(expected)
    val edited = expected + "\n\nReviewed."
    composeTestRule.onNodeWithTag("summary_preview").performTextReplacement(edited)
    composeTestRule.onNodeWithTag("summary_save").performClick()
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithTag("summary_saved").fetchSemanticsNodes().isNotEmpty()
    }
    runBlocking {
      val generated = notesRepository().listActive().single { it.origin == NoteOrigin.AI }
      assertEquals(edited, generated.bodyMarkdown)
      val sources = summaryAiRepository().sourcesForResult(generated.aiResultId!!)
      assertEquals(listOf(first.id, second.id), sources.map { it.noteId })
      assertEquals(listOf("Travel", "Garden"), sources.map { it.noteTitleSnapshot })
    }
  }

  private fun openAllSummaries(count: Int) {
    seedInstalledLlmPack()
    openTransform()
    waitForRows(count)
    composeTestRule.onNodeWithTag("transform_select_all").performClick()
    waitForActionEnabled(count)
    composeTestRule.onNodeWithTag("transform_action").performClick()
    waitForPrompt()
  }

  @Test
  fun discardCompletedSummaryLeavesLibraryUnchanged() {
    seedNote("Discard source", 2_000)
    seedNote("Other source", 1_000)
    openAllSummaries(2)
    waitForSummaryComplete(
      "## 1. Discard source\n\n- Deterministic device-test source 1.\n\n" +
        "## 2. Other source\n\n- Deterministic device-test source 2.",
    )
    composeTestRule.onNodeWithTag("summary_discard").performClick()
    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
    runBlocking { assertEquals(2, notesRepository().listActive().size) }
  }

  @Test
  fun stopStreamingSummaryAndRecreateKeepsFakeIsolation() {
    seedNote("Slow summary", 2_000)
    seedNote("Other source", 1_000)
    openAllSummaries(2)
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithTag("summary_preview").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.activityRule.scenario.recreate()
    composeTestRule.waitForIdle()
    composeTestRule.onNodeWithTag("summary_stop").performClick()
    composeTestRule.onNodeWithTag("summary_retry").assertIsDisplayed()
    composeTestRule.onNodeWithTag("summary_save").assertDoesNotExist()
    composeTestRule.onNodeWithTag("summary_discard").performClick()
    runBlocking { assertEquals(2, notesRepository().listActive().size) }
  }

  private fun openSummary(title: String) {
    seedInstalledLlmPack()
    openTransform()
    waitForRows(1)
    row(title).performClick()
    waitForActionEnabled(1)
    composeTestRule.onNodeWithTag("transform_action").performClick()
    waitForPrompt()
  }

  private fun waitForSummaryComplete(expected: String = TEST_SUMMARY_MARKDOWN) {
    composeTestRule.waitUntil(5_000) {
      composeTestRule.onAllNodesWithTag("summary_save").fetchSemanticsNodes().isNotEmpty()
    }
    composeTestRule.onNodeWithTag("summary_preview").assertTextContains(expected)
  }

  private fun assertNoDeferredControls() {
    composeTestRule.onAllNodesWithTag("transform_preset_chip").assertCountEquals(0)
    for (label in listOf(
      R.string.transform_preset_key_insights, R.string.transform_preset_action_items,
      R.string.transform_preset_timeline, R.string.transform_preset_generate_note,
    )) composeTestRule.onAllNodesWithText(string(label)).assertCountEquals(0)
  }

  private fun openTransform() {
    composeTestRule.waitForShell()
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
  }

  private fun row(title: String) =
    composeTestRule.onNode(hasTestTag("transform_note_row") and hasText(title))

  private fun waitForRows(count: Int) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("transform_note_row").fetchSemanticsNodes().size == count
    }
  }

  private fun waitForEmptyState() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("transform_empty_title").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForActionEnabled(selected: Int) {
    val label = string(R.string.transform_action, selected)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(hasTestTag("transform_action") and hasText(label) and isEnabled())
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
  }

  private fun waitForPrompt() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("transform_prompt_screen").fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun assertCount(selected: Int) {
    waitForCount(selected)
    composeTestRule
      .onNodeWithTag("transform_selected_count")
      .assertTextEquals(quantityString(R.plurals.transform_selected_count, selected))
  }

  private fun waitForCount(selected: Int) {
    val expected = quantityString(R.plurals.transform_selected_count, selected)
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule
        .onAllNodes(hasTestTag("transform_selected_count") and hasText(expected))
        .fetchSemanticsNodes()
        .isNotEmpty()
    }
  }

  private fun waitForNotes() {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("notes_screen").fetchSemanticsNodes().isNotEmpty() &&
        (
          composeTestRule.onAllNodesWithTag("note_card").fetchSemanticsNodes().isNotEmpty() ||
            composeTestRule.onAllNodesWithTag("notes_empty_title").fetchSemanticsNodes().isNotEmpty()
          )
    }
  }

  private fun waitForNotesCondition(condition: () -> Boolean) {
    composeTestRule.waitUntil(timeoutMillis = 5_000, condition = condition)
  }

  private fun noteCardTitles(): Set<String> =
    composeTestRule
      .onAllNodesWithTag("note_card")
      .fetchSemanticsNodes()
      .mapNotNull { node ->
        node.config.getOrNull(SemanticsProperties.Text)?.firstOrNull()?.text
      }
      .toSet()

  private fun seedTag(name: String): Tag = runBlocking { tagRepository().getOrCreate(name, 1_000) }

  private fun seedNote(title: String, updatedAt: Long): Note =
    runBlocking {
      notesRepository().create(
        Note(
          title = title,
          bodyMarkdown = "body",
          origin = NoteOrigin.USER,
          createdAt = 1_000,
          updatedAt = updatedAt,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }
}
