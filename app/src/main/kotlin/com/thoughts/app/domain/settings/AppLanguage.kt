package com.thoughts.app.domain.settings

import java.util.Locale
import kotlinx.coroutines.flow.Flow

/**
 * The owner's explicit app language.
 *
 * It is a local preference, defaults to [ENGLISH] and never follows the Android device locale.
 * The value drives both the Compose UI and the language of each new AI execution.
 */
enum class AppLanguage(val code: String) {
  ENGLISH("en"),
  SPANISH("es");

  /** The Java locale applied by the app-level localization provider. */
  val locale: Locale
    get() = Locale.forLanguageTag(code)

  companion object {
    /** Unknown, missing or legacy stored values fall back to the English default. */
    fun fromCode(code: String?): AppLanguage =
      entries.firstOrNull { language -> language.code.equals(code, ignoreCase = true) }
        ?: ENGLISH
  }
}

/**
 * Local preference boundary for the app language.
 *
 * The shell resolves the flow once and passes plain values down. Each new Ask/summary execution
 * snapshots the value at submit time, so changing the preference never rewrites a running request,
 * a streamed draft or an existing answer.
 */
interface AppLanguageStore {
  val language: Flow<AppLanguage>

  suspend fun set(language: AppLanguage)

  /** Test/QA support: removes the stored choice so the English default applies again. */
  suspend fun clear()
}
