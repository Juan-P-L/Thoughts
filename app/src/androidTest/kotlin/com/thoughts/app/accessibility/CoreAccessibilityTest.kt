package com.thoughts.app.accessibility

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.junit4.accessibility.enableAccessibilityChecks
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.ai.download.PinnedModelPacks
import com.thoughts.app.domain.model.*
import com.thoughts.app.domain.setup.*
import com.thoughts.app.feature.ai.*
import com.thoughts.app.feature.askai.*
import com.thoughts.app.feature.notes.*
import com.thoughts.app.feature.transform.*
import com.thoughts.app.ui.ai.AiSetupScreen
import com.thoughts.app.ui.askai.AskAiScreen
import com.thoughts.app.ui.notes.*
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.theme.ThoughtsTheme
import com.thoughts.app.ui.transform.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Stateless fixtures: scanner exercises the real composables without touching stored user data. */
@RunWith(AndroidJUnit4::class)
class CoreAccessibilityTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  private val readiness = deriveAiReadiness(emptyList(), null)
  private val setup = AiSetupUiState(readiness,
    buildModelPackRows(PinnedModelPacks.PRODUCTION, readiness, ModelPackDownloadStatus.Idle, false),
    false, false, ModelPackDownloadStatus.Idle, false,
    EngineWarmupPhase.Cold, EngineWarmupPhase.Cold, null)

  private fun audit(content: @Composable () -> Unit) {
    rule.setContent { ThoughtsTheme { content() } }
    rule.enableAccessibilityChecks()
    rule.onRoot().tryPerformAccessibilityChecks()
  }

  @Test fun populatedEditorKeepsFieldNamesAndFormattingTargets() {
    audit {
      NoteEditorScreen(NoteEditorUiState(noteId = 1, isLoading = false,
        title = TextFieldValue("Weekend ideas"), body = TextFieldValue("Take the train.")),
        {}, {}, {}, {}, {}, {}, {}, {})
    }
    rule.onNodeWithTag("note_editor_title").assertContentDescriptionEquals("Title")
    rule.onNodeWithTag("note_editor_body").assertContentDescriptionEquals("Start writing in Markdown")
    listOf("format_bold", "format_italic", "format_bullet", "format_checklist", "format_link",
      "note_editor_preview_toggle").forEach {
      rule.onNodeWithTag(it).assertWidthIsAtLeast(48.dp)
        .assertHeightIsAtLeast(48.dp)
    }
  }
  @Test fun largeTextEditorRemainsReachableWithLandscapeKeyboard() {
    rule.activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
    rule.waitUntil(10_000) {
      rule.activity.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    }
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
        ThoughtsTheme {
          NoteEditorScreen(NoteEditorUiState(noteId=1, isLoading=false,
            title=TextFieldValue("Weekend ideas"), body=TextFieldValue("Take the train.")),
            {}, {}, {}, {}, {}, {}, {}, {})
        }
      }
    }
    rule.onNodeWithTag("note_editor_body").performScrollTo().performClick()
    rule.waitUntil(10_000) {
      androidx.core.view.ViewCompat.getRootWindowInsets(rule.activity.window.decorView)
        ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
    }
    rule.onNodeWithTag("note_editor_body").performScrollTo().assertIsDisplayed()
    rule.onNodeWithTag("format_bold").assertIsDisplayed()
    androidx.test.espresso.Espresso.closeSoftKeyboard()
  }
  @Test fun notesActionsAreNamed() {
    val note = Note(id=1, title="Weekend ideas", bodyMarkdown="Take the train.",
      origin=NoteOrigin.USER, createdAt=1, updatedAt=1, indexState=IndexState.NOT_INDEXED)
    val item = NoteListItem(note, emptyList())
    audit { NoteCard(item, 1, {}, {}) }
    rule.onNodeWithContentDescription("Delete note: Weekend ideas").assertHasClickAction()
  }
  @Test fun transformSelectionScanner() = audit {
    TransformScreen(TransformSelectionUiState(isLoading=false),
      AiGateState(AiCapability.TRANSFORM, readiness.transform, EngineWarmupPhase.Cold),
      {}, {}, {}, {}, {}, {})
  }
  @Test fun summaryResultScanner() = audit {
    TransformPromptScreen(TransformPromptUiState(phase=TransformPromptPhase.COMPLETED,
      sourceCount=1, draftMarkdown="The review is on Friday."),
      {}, {}, {}, {}, {}, {}, {}, {})
  }
  @Test fun askCompletionScanner() = audit {
    AskAiScreen(setup, {}, {}, session=AskAiUiState(question="When is the review?",
      answer="The review is on Friday.", phase=AskPhase.ANSWERED))
  }
  @Test fun setupScanner() = audit { AiSetupScreen(setup, {}, {}, {}, {}, {}, {}) }
  @Test fun settingsScanner() = audit { SettingsScreen(readiness, {}) }

  @Test fun settingsLanguageRowsAreSelectableAndAtLeast48Dp() {
    audit { SettingsScreen(readiness, {}) }
    rule.onNodeWithTag("settings_list")
      .performScrollToNode(hasTestTag("settings_language_english"))
    rule.onNodeWithTag("settings_language_english")
      .assertIsSelected()
      .assertHeightIsAtLeast(48.dp)
    rule.onNodeWithTag("settings_language_spanish")
      .assertIsNotSelected()
      .assertHeightIsAtLeast(48.dp)
  }

  @Test fun askGuidanceStaysReachableAt320DpAnd2x() {
    narrowLargeText {
      AskAiScreen(setup, {}, {}, session = AskAiUiState())
    }
    rule.onNodeWithTag("ask_language_guidance").performScrollTo().assertIsDisplayed()
    rule.onRoot().tryPerformAccessibilityChecks()
  }

  @Test fun transformGuidanceStaysReachableAt320DpAnd2x() {
    narrowLargeText {
      TransformScreen(
        TransformSelectionUiState(isLoading = false),
        AiGateState(AiCapability.TRANSFORM, readiness.transform, EngineWarmupPhase.Cold),
        {}, {}, {}, {}, {}, {},
      )
    }
    rule.onNodeWithTag("transform_language_guidance").assertIsDisplayed()
    rule.onRoot().tryPerformAccessibilityChecks()
  }

  private fun narrowLargeText(content: @Composable () -> Unit) {
    rule.setContent {
      val density = LocalDensity.current
      CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
        ThoughtsTheme {
          Box(Modifier.width(320.dp).fillMaxHeight()) { content() }
        }
      }
    }
    rule.enableAccessibilityChecks()
  }
}