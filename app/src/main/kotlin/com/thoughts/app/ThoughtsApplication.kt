package com.thoughts.app

import android.app.Application
import dagger.hilt.android.HiltAndroidApp

/**
 * Application entry point. Hilt needs it to generate the app-level dependency graph.
 *
 * No dependencies are provided yet; repositories, the AI engines and the ObjectBox store are added
 * by the features that own them.
 */
@HiltAndroidApp
class ThoughtsApplication : Application()
