package com.thoughts.app.feature.settings

import com.thoughts.app.domain.settings.AppLanguageStore
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

/**
 * Exposes the app-language preference to the Navigation 3 shell and the debug test seams without
 * adding `hilt-navigation-compose`.
 *
 * The shell resolves this entry point once, collects the flow and passes plain [com.thoughts.app.domain.settings.AppLanguage]
 * values down, so screens stay stateless.
 */
@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppLanguageEntryPoint {
  fun appLanguageStore(): AppLanguageStore
}
