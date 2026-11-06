package com.thoughts.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.thoughts.app.ui.theme.ThoughtsTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    enableEdgeToEdge()
    // enableEdgeToEdge() turns contrast enforcement on. The app draws its own bottom bar to the
    // screen edge, so the system scrim would double the navigation bar background.
    window.isNavigationBarContrastEnforced = false

    setContent { ThoughtsTheme { ThoughtsApp() } }
  }
}
