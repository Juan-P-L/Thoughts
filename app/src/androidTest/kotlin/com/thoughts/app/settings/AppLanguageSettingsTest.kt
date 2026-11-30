package com.thoughts.app.settings

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.R
import com.thoughts.app.ai.clearAiSetup
import com.thoughts.app.ai.seedInstalledLlmPack
import com.thoughts.app.ai.seedInstalledModelPacks
import com.thoughts.app.askai.AskTestActivity
import com.thoughts.app.askai.DeviceAskGenerator
import com.thoughts.app.domain.model.IndexState
import com.thoughts.app.domain.model.Note
import com.thoughts.app.domain.model.NoteOrigin
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.notes.clearLibrary
import com.thoughts.app.notes.notesRepository
import com.thoughts.app.transform.DeviceSummaryGenerator
import com.thoughts.app.transform.createSummaryComposeRule
import com.thoughts.app.waitForShell
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device coverage for the app-language preference: fresh English default, immediate whole-UI
 * switching, persistence across navigation and recreation, untouched notes, per-execution
 * request language and localized guidance.
 */
@RunWith(AndroidJUnit4::class)
class AppLanguageSettingsTest {

  @get:Rule val rule = createSummaryComposeRule()

  @Before
  fun setUp() {
    clearLibrary()
    clearAiSetup()
    clearAppLanguage()
  }

  @After
  fun tearDown() {
    clearAppLanguage()
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun freshStateIsEnglishAndSpanishAppliesImmediatelyAndPersists() {
    val note = seedNote()
    openSettings()

    // Fresh state: English regardless of the device locale, endonyms always visible.
    rule.onNodeWithTag("settings_language_english").assertIsSelected()
    rule.onNodeWithTag("settings_language_spanish").assertIsNotSelected()
    rule.onNodeWithTag("settings_language_english").assertTextContains("English")
    rule.onNodeWithTag("settings_language_spanish").assertTextContains("Español")
    rule.onNodeWithText(appString(R.string.settings_section_language, AppLanguage.ENGLISH))
      .assertIsDisplayed()

    rule.onNodeWithTag("settings_language_spanish").performClick()

    // The whole UI switches without restart: Settings and the bottom bar are Spanish.
    waitForText(appString(R.string.settings_section_language, AppLanguage.SPANISH))
    rule.onNodeWithTag("settings_language_spanish").assertIsSelected()
    rule.onNodeWithTag("settings_language_english").assertIsNotSelected()
    rule.onNodeWithText(appString(R.string.destination_notes, AppLanguage.SPANISH))
      .assertIsDisplayed()

    // Leaving and returning keeps the selection.
    rule.onNodeWithContentDescription(appString(R.string.action_back, AppLanguage.SPANISH))
      .performClick()
    waitForTag("notes_screen")
    rule.onNodeWithContentDescription(appString(R.string.notes_open_settings, AppLanguage.SPANISH))
      .performClick()
    waitForTag("settings_screen")
    scrollToLanguage()
    rule.onNodeWithTag("settings_language_spanish").assertIsSelected()

    // Recreation restores the same preference and language.
    rule.activityRule.scenario.recreate()
    rule.waitForShell()
    waitForTag("settings_screen")
    scrollToLanguage()
    rule.onNodeWithTag("settings_language_spanish").assertIsSelected()
    rule.onNodeWithText(appString(R.string.settings_section_language, AppLanguage.SPANISH))
      .assertIsDisplayed()

    // The choice is persisted, and switching language never touches stored notes.
    assertEquals(AppLanguage.SPANISH, runBlocking { appLanguageStore().language.first() })
    val stored = runBlocking { notesRepository().listActive().single { it.id == note.id } }
    assertEquals("Idioma note", stored.title)
    assertEquals("Cuerpo original", stored.bodyMarkdown)
    assertEquals(note.createdAt, stored.createdAt)
    assertEquals(note.updatedAt, stored.updatedAt)
  }

  private fun openSettings() {
    rule.waitForShell()
    rule.onNodeWithContentDescription(appString(R.string.notes_open_settings, AppLanguage.ENGLISH))
      .performClick()
    waitForTag("settings_screen")
    scrollToLanguage()
  }

  private fun scrollToLanguage() {
    rule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("settings_language_english"))
  }

  private fun waitForTag(tag: String) {
    rule.waitUntil(10_000) {
      rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun waitForText(text: String) {
    rule.waitUntil(10_000) {
      rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
    }
  }

  private fun seedNote(): Note =
    runBlocking {
      notesRepository().create(
        Note(
          title = "Idioma note",
          bodyMarkdown = "Cuerpo original",
          origin = NoteOrigin.USER,
          createdAt = 4_242L,
          updatedAt = 4_243L,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }
}

@RunWith(AndroidJUnit4::class)
class AppLanguageAskExecutionTest {

  @get:Rule val rule = createAndroidComposeRule<AskTestActivity>()

  @Before
  fun setUp() {
    clearLibrary()
    clearAiSetup()
    clearAppLanguage()
    DeviceAskGenerator.requests.clear()
    DeviceAskGenerator.sources = emptyList()
    DeviceAskGenerator.cancellations = 0
    seedAppLanguage(AppLanguage.SPANISH)
    seedInstalledModelPacks(indexUsable = true)
  }

  @After
  fun tearDown() {
    clearAppLanguage()
    DeviceAskGenerator.sources = emptyList()
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun askRequestUsesSpanishWhileTheDeviceLocaleIsUnchanged() {
    rule.waitForShell()
    val deviceLanguage = rule.activity.resources.configuration.locales[0].language

    rule.onNodeWithTag("bottom_nav_ask_ai").performClick()
    rule.waitUntil(10_000) {
      rule.onAllNodes(hasTestTag("ask_input") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onAllNodesWithText(appString(R.string.ask_ai_title, AppLanguage.SPANISH)).onFirst()
      .assertIsDisplayed()
    rule.onNodeWithTag("ask_language_guidance")
      .assertTextEquals(appString(R.string.ask_ai_language_guidance, AppLanguage.SPANISH))

    rule.onNodeWithTag("ask_input").performTextReplacement("¿Cuándo es la revisión?")
    rule.waitUntil(10_000) {
      rule.onAllNodes(hasTestTag("ask_send") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("ask_send").performClick()

    rule.waitUntil(10_000) { DeviceAskGenerator.requests.isNotEmpty() }
    assertEquals("es", DeviceAskGenerator.requests.single().language)
    // The preference changes the app, never the device configuration.
    assertEquals(deviceLanguage, rule.activity.resources.configuration.locales[0].language)
    rule.waitUntil(10_000) {
      rule.onAllNodesWithTag("ask_answer").fetchSemanticsNodes().isNotEmpty()
    }
  }
}

@RunWith(AndroidJUnit4::class)
class AppLanguageSummaryExecutionTest {

  @get:Rule val rule = createSummaryComposeRule()

  @Before
  fun setUp() {
    clearLibrary()
    clearAiSetup()
    clearAppLanguage()
    DeviceSummaryGenerator.requests.clear()
    seedAppLanguage(AppLanguage.SPANISH)
    seedInstalledLlmPack()
    seedNote("Slow summary")
  }

  @After
  fun tearDown() {
    clearAppLanguage()
    DeviceSummaryGenerator.requests.clear()
    clearLibrary()
    clearAiSetup()
  }

  @Test
  fun summaryRequestsUseSpanishAndRetryUsesTheCurrentLanguage() {
    rule.waitForShell()
    rule.onNodeWithTag("bottom_nav_transform").performClick()
    rule.waitUntil(10_000) {
      rule.onAllNodesWithTag("transform_note_row").fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("transform_language_guidance")
      .assertTextEquals(appString(R.string.transform_language_guidance, AppLanguage.SPANISH))
    rule.onNode(hasTestTag("transform_note_row") and hasText("Slow summary")).performClick()
    rule.waitUntil(5_000) {
      rule.onAllNodes(hasTestTag("transform_action") and isEnabled()).fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("transform_action").performClick()

    rule.waitUntil(5_000) {
      rule.onAllNodesWithTag("summary_stop").fetchSemanticsNodes().isNotEmpty()
    }
    assertEquals("es", DeviceSummaryGenerator.requests.single().language)
    rule.onNodeWithTag("summary_stop").performClick()
    rule.waitUntil(5_000) {
      rule.onAllNodesWithTag("summary_retry").fetchSemanticsNodes().isNotEmpty()
    }

    // A new execution uses the current UI language; the earlier request keeps its snapshot.
    seedAppLanguage(AppLanguage.ENGLISH)
    rule.waitUntil(10_000) {
      rule.onAllNodesWithText(appString(R.string.summary_retry, AppLanguage.ENGLISH))
        .fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("summary_retry").performClick()
    rule.waitUntil(10_000) { DeviceSummaryGenerator.requests.size == 2 }
    assertEquals("es", DeviceSummaryGenerator.requests[0].language)
    assertEquals("en", DeviceSummaryGenerator.requests[1].language)

    rule.waitUntil(5_000) {
      rule.onAllNodesWithTag("summary_stop").fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("summary_stop").performClick()
    rule.waitUntil(5_000) {
      rule.onAllNodesWithTag("summary_discard").fetchSemanticsNodes().isNotEmpty()
    }
    rule.onNodeWithTag("summary_discard").performClick()
  }

  private fun seedNote(title: String) {
    runBlocking {
      notesRepository().create(
        Note(
          title = title,
          bodyMarkdown = "body",
          origin = NoteOrigin.USER,
          createdAt = 1_000L,
          updatedAt = 2_000L,
          indexState = IndexState.NOT_INDEXED,
        ),
      )
    }
  }
}
