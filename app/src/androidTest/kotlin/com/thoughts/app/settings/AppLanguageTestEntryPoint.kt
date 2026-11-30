package com.thoughts.app.settings

import android.content.Context
import android.content.res.Configuration
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.test.core.app.ApplicationProvider
import com.thoughts.app.domain.settings.AppLanguage
import com.thoughts.app.domain.settings.AppLanguageStore
import com.thoughts.app.feature.settings.AppLanguageEntryPoint
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.runBlocking

/**
 * Instrumented-test access to the same app-language preference the app uses.
 *
 * The entry point itself is the production `AppLanguageEntryPoint`; a Hilt entry point declared
 * only in `androidTest` cannot be cast from the application component.
 */
fun appLanguageStore(): AppLanguageStore =
  EntryPointAccessors.fromApplication(
    ApplicationProvider.getApplicationContext<Context>(),
    AppLanguageEntryPoint::class.java,
  ).appLanguageStore()

/** Seeds the persisted choice before the shell resolves it. */
fun seedAppLanguage(language: AppLanguage) {
  runBlocking { appLanguageStore().set(language) }
}

/** Removes the stored choice so the English default applies again. */
fun clearAppLanguage() {
  runBlocking { appLanguageStore().clear() }
}

/**
 * Resolves a string with an explicit app language, independent of the device locale and of the
 * activity configuration. Localized assertions must use this instead of `activity.getString`,
 * which only reflects the device locale.
 */
fun appString(@StringRes resId: Int, language: AppLanguage, vararg formatArgs: Any): String =
  appContext(language).getString(resId, *formatArgs)

/** Quantity-string counterpart of [appString] for localized plurals. */
fun appQuantityString(
  @PluralsRes resId: Int,
  quantity: Int,
  language: AppLanguage,
): String = appContext(language).resources.getQuantityString(resId, quantity, quantity)

private fun appContext(language: AppLanguage): Context {
  val context = ApplicationProvider.getApplicationContext<Context>()
  val configuration =
    Configuration(context.resources.configuration).apply { setLocale(language.locale) }
  return context.createConfigurationContext(configuration)
}
