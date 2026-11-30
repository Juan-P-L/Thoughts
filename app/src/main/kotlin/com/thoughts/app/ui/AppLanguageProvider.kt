package com.thoughts.app.ui

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import com.thoughts.app.domain.settings.AppLanguage

/**
 * Applies the owner-selected [language] to the whole Compose tree.
 *
 * Only the locale of the current configuration is replaced; density, screen size, orientation,
 * uiMode and font scale are copied unchanged. `stringResource`, `pluralStringResource` and
 * `DateFormat` resolve through [LocalContext], so every screen switches immediately without an
 * activity recreation: in-flight Transform prompts and the Ask session keep their ViewModel state.
 *
 * The provided context deliberately wraps the original one instead of using
 * `createConfigurationContext` directly. A bare configuration context is not an Activity and does
 * not expose the Activity's `ActivityResultRegistryOwner`, `OnBackPressedDispatcherOwner` or
 * `SavedStateRegistryOwner`, which would break `rememberLauncherForActivityResult` (backup
 * export/import) and back handling. Wrapping keeps that chain intact and only swaps resources.
 *
 * This is deliberately not AppCompat `LocaleManager`, `android:localeConfig` or the Android 13
 * per-app language picker. The preference belongs to the app, not to the platform.
 */
@Composable
fun AppLanguageProvider(
  language: AppLanguage,
  content: @Composable () -> Unit,
) {
  val configuration = LocalConfiguration.current
  val context = LocalContext.current
  val localizedConfiguration =
    remember(configuration, language) {
      Configuration(configuration).apply { setLocale(language.locale) }
    }
  val localizedContext =
    remember(context, localizedConfiguration) {
      LocalizedContext(context, localizedConfiguration)
    }

  CompositionLocalProvider(
    LocalConfiguration provides localizedConfiguration,
    LocalContext provides localizedContext,
    content = content,
  )
}

/**
 * A context that resolves resources in the app language while delegating every other lookup
 * (Activity, result registry, dispatcher, saved state, services) to the original context.
 */
private class LocalizedContext(
  base: Context,
  configuration: Configuration,
) : ContextWrapper(base) {

  private val localizedResources: Resources =
    base.createConfigurationContext(configuration).resources

  override fun getResources(): Resources = localizedResources

  override fun getAssets(): AssetManager = localizedResources.assets
}
