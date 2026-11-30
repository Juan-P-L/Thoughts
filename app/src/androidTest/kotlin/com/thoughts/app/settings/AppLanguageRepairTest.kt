package com.thoughts.app.settings

import android.annotation.SuppressLint
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.thoughts.app.R
import com.thoughts.app.data.preferences.DataStoreAppLanguageStore
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.settings.AppLanguageStore
import com.thoughts.app.domain.setup.deriveAiReadiness
import com.thoughts.app.feature.settings.AppLanguageSelection
import com.thoughts.app.ui.AppLanguageProvider
import com.thoughts.app.ui.settings.SettingsScreen
import com.thoughts.app.ui.theme.ThoughtsTheme
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Local injected configurations and synthetic stores only: no device locale or user data changes. */
@RunWith(AndroidJUnit4::class)
class AppLanguageRepairTest {
  @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

  // This regression intentionally inspects both resource and Compose configurations.
  @SuppressLint("LocalContextConfigurationRead")
  @Test fun unsetPreferenceUsesEnglishOverSpanishBaseAndPreservesConfigurationAndOwners() {
    val emptyStore = object : DataStore<Preferences> {
      override val data = MutableStateFlow<Preferences>(emptyPreferences())
      override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        transform(data.value).also { data.value = it }
    }
    val default = runBlocking { DataStoreAppLanguageStore(emptyStore).language.first() }
    assertEquals(AppLanguage.ENGLISH, default)
    val spanish = Configuration(rule.activity.resources.configuration).apply {
      setLocale(Locale.forLanguageTag("es-ES"))
      fontScale = 1.3f
      densityDpi = 320
      orientation = Configuration.ORIENTATION_LANDSCAPE
      screenWidthDp = 640
      screenHeightDp = 320
    }
    val spanishResources = rule.activity.createConfigurationContext(spanish).resources
    val spanishBase = object : ContextWrapper(rule.activity) {
      override fun getResources(): Resources = spanishResources
    }
    assertEquals("es", spanishBase.resources.configuration.locales[0].language)
    assertEquals("Ajustes", spanishBase.getString(R.string.settings_title))
    rule.setContent {
      val activity = LocalActivity.current
      val results = LocalActivityResultRegistryOwner.current
      val back = LocalOnBackPressedDispatcherOwner.current
      val savedState = LocalSavedStateRegistryOwner.current
      CompositionLocalProvider(LocalContext provides spanishBase, LocalConfiguration provides spanish) {
        AppLanguageProvider(default) {
          val actual = LocalConfiguration.current
          assertEquals("en", actual.locales[0].language)
          val expected = Configuration(spanish).apply { setLocale(AppLanguage.ENGLISH.locale) }
          assertEquals(expected, actual)
          assertEquals(expected, LocalContext.current.resources.configuration)
          assertSame(activity, LocalActivity.current)
          assertSame(results, LocalActivityResultRegistryOwner.current)
          assertSame(back, LocalOnBackPressedDispatcherOwner.current)
          assertSame(savedState, LocalSavedStateRegistryOwner.current)
          // The same lookup that Settings' SAF launchers need must also survive the wrapper.
          rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { }
          Text(stringResource(R.string.settings_title))
        }
      }
    }
    rule.onNodeWithText("Settings").assertIsDisplayed()
    rule.onNodeWithText("Ajustes").assertDoesNotExist()
  }

  @Test fun writeFailureIsVisibleInPreviousLanguageAndSuccessfulRetryChangesSelection() {
    val store = FaultStore()
    val selection = AppLanguageSelection(store)
    rule.setContent {
      val language by store.language.collectAsState()
      val failed by selection.failedLanguage.collectAsState()
      val scope = rememberCoroutineScope()
      AppLanguageProvider(language) {
        ThoughtsTheme {
          SettingsScreen(
            deriveAiReadiness(emptyList(), null),
            onBack = {},
            language = language,
            onSelectLanguage = { chosen -> scope.launch { selection.select(chosen) } },
            languageWriteFailed = failed != null,
            onRetryLanguage = { failed?.let { chosen -> scope.launch { selection.select(chosen) } } },
          )
        }
      }
    }
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_language_spanish"))
    rule.onNodeWithTag("settings_language_spanish").performClick()
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_language_retry"))
    rule.onNodeWithTag("settings_language_write_error")
      .assertTextEquals("Could not save the language. Your previous choice is still active.")
    assertEquals(AppLanguage.ENGLISH, store.language.value)
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_language_english"))
    rule.onNodeWithTag("settings_language_english").assertIsSelected()
    rule.runOnIdle { store.failWrite = false }
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_language_retry"))
    rule.onNodeWithTag("settings_language_retry").performClick()
    rule.waitUntil(5_000) { store.language.value == AppLanguage.SPANISH }
    rule.onNodeWithTag("settings_language_write_error").assertDoesNotExist()
    rule.onNodeWithTag("settings_list").performScrollToNode(hasTestTag("settings_language_spanish"))
    rule.onNodeWithTag("settings_language_spanish").assertIsSelected()
    rule.onNodeWithText("Idioma").assertIsDisplayed()
  }

  private class FaultStore : AppLanguageStore {
    override val language = MutableStateFlow(AppLanguage.ENGLISH)
    var failWrite = true
    override suspend fun set(language: AppLanguage) {
      if (failWrite) throw IOException("No space")
      this.language.value = language
    }
    override suspend fun clear() { language.value = AppLanguage.ENGLISH }
  }
}
