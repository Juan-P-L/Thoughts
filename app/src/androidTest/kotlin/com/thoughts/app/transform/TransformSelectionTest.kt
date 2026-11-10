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
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.MainActivity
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
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransformSelectionTest {

  @get:Rule val composeTestRule = createAndroidComposeRule<MainActivity>()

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
  fun presetChipsAreVisibleAndSingleChoice() {
    seedNote("A", 2_000)
    openTransform()
    waitForRows(1)

    waitForPresetChips(5)
    presetChip("Summarize").assertIsSelected()
    presetChip("Key insights").assertIsNotSelected()
    presetChip("Action items").assertIsNotSelected()
    presetChip("Timeline").assertIsNotSelected()
    presetChip("Generate note").assertIsNotSelected()

    presetChip("Key insights").performScrollTo().performClick()
    presetChip("Key insights").assertIsSelected()
    presetChip("Summarize").assertIsNotSelected()

    presetChip("Timeline").performScrollTo().performClick()
    presetChip("Timeline").assertIsSelected()
    presetChip("Key insights").assertIsNotSelected()
  }

  @Test
  fun transformActionOpensPromptWithSelectionAndPreset() {
    seedNote("A", 3_000)
    seedNote("C", 1_000)
    seedInstalledLlmPack()
    openTransform()
    waitForRows(2)

    row("A").performClick()
    row("C").performClick()
    presetChip("Key insights").performScrollTo().performClick()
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
      .assertTextEquals(string(R.string.transform_prompt_preset, string(R.string.transform_preset_key_insights)))

    composeTestRule
      .onNodeWithContentDescription(string(R.string.action_back))
      .performClick()

    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
    composeTestRule
      .onNodeWithTag("transform_action")
      .assertTextEquals(string(R.string.transform_action, 2))
    presetChip("Key insights").assertIsSelected()
    row("A").assertIsOn()
    row("C").assertIsOn()
  }

  @Test
  fun emptyLibraryHidesRowsButKeepsPresetsAndDisablesTheAction() {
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

    waitForPresetChips(5)
    presetChip("Summarize").assertIsSelected()
    presetChip("Action items").performScrollTo().performClick()
    presetChip("Action items").assertIsSelected()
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

  private fun openTransform() {
    composeTestRule.onNodeWithTag("bottom_nav_transform").performClick()
    composeTestRule.onNodeWithTag("transform_screen").assertIsDisplayed()
  }

  private fun row(title: String) =
    composeTestRule.onNode(hasTestTag("transform_note_row") and hasText(title))

  private fun presetChip(label: String) =
    composeTestRule.onNode(hasTestTag("transform_preset_chip") and hasText(label))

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

  private fun waitForPresetChips(count: Int) {
    composeTestRule.waitUntil(timeoutMillis = 5_000) {
      composeTestRule.onAllNodesWithTag("transform_preset_chip").fetchSemanticsNodes().size == count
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
