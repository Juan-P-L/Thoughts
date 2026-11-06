package com.thoughts.app

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

/**
 * Navigation destinations. Only the placeholder destination exists in the bootstrap slice; the
 * Notes, Transform, Ask AI and Settings destinations are added by the app-shell feature.
 */
@Serializable data object Main : NavKey
