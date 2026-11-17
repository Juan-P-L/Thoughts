package com.thoughts.app.askai

import android.os.Bundle
import android.content.res.Configuration
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.thoughts.app.ThoughtsApp
import com.thoughts.app.domain.ai.*
import com.thoughts.app.ui.theme.ThoughtsTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow

/** Explicit debug-only seam, installed on every recreation; never bundled in release. */
class AskTestActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
    setContent {
      val current = LocalConfiguration.current
      val configuration = Configuration(current).apply {
        DeviceAskGenerator.language?.let { setLocale(Locale.forLanguageTag(it)) }
      }
      CompositionLocalProvider(LocalConfiguration provides configuration) {
        ThoughtsTheme { ThoughtsApp(askGenerator = DeviceAskGenerator) }
      }
    }
  }
}

object DeviceAskGenerator : AskAnswerGenerator {
  var language: String? by mutableStateOf(null)
  val requests = java.util.concurrent.CopyOnWriteArrayList<AskRequest>()
  @Volatile var sources: List<AskSource> = emptyList()
  @Volatile var cancellations = 0
  override fun generate(request: AskRequest) = flow {
    requests += request
    try {
      emit(AskEvent.Stage(AskStage.GENERATING))
      emit(AskEvent.Delta("Partial test answer"))
      if (request.question.startsWith("Slow")) awaitCancellation()
      emit(AskEvent.Completed("Test answer: ${request.question} (${request.language})", sources))
    } finally { cancellations++ }
  }
}
