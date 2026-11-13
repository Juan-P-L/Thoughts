package com.thoughts.app.transform

import android.content.res.Configuration
import android.os.Bundle
import android.os.LocaleList
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.thoughts.app.ThoughtsApp
import com.thoughts.app.ai.prompting.SourceSummaryMarkdown
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryFailure
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.ui.theme.ThoughtsTheme
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow

const val TEST_SUMMARY_MARKDOWN = "## Test summary\n\n- Deterministic device-test result"

/** Non-exported debug-only host; release builds do not contain this class or its fake. */
class SummaryTestActivity : ComponentActivity() {
  private var localeOverrideLanguage by mutableStateOf<String?>(null)
  val summaryController: SummaryTestController by lazy {
    ViewModelProvider(this)[SummaryTestController::class.java]
  }

  /** Scoped Compose resources only: never mutates system/process locales or base resources. */
  fun setTestLanguage(language: String?) { localeOverrideLanguage = language }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    localeOverrideLanguage = savedInstanceState?.getString("summaryTestLanguage")
    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
    setContent {
      val baseContext = LocalContext.current
      val baseConfiguration = LocalConfiguration.current
      val language = localeOverrideLanguage
      val context = remember(baseContext, baseConfiguration, language) {
        if (language == null) baseContext else baseContext.createConfigurationContext(
          Configuration(baseConfiguration).apply { setLocales(LocaleList.forLanguageTags(language)) },
        )
      }
      CompositionLocalProvider(
        LocalContext provides context,
        LocalConfiguration provides context.resources.configuration,
      ) {
        ThoughtsTheme { ThoughtsApp(summaryGenerator = summaryController) }
      }
    }
  }

  override fun onSaveInstanceState(outState: Bundle) {
    outState.putString("summaryTestLanguage", localeOverrideLanguage)
    super.onSaveInstanceState(outState)
  }
}

enum class SummaryTestOutcome { NORMAL, PAUSED, FAILED }

/** Retained request capture lets route tests distinguish a retained draft from a new invocation. */
class SummaryTestController : ViewModel(), SelectionSummaryGenerator {
  val requests = CopyOnWriteArrayList<SummaryRequest>()
  var outcome = SummaryTestOutcome.NORMAL

  override fun generate(request: SummaryRequest) = flow {
    requests += request
    val invocationOutcome = outcome
    if (invocationOutcome == SummaryTestOutcome.FAILED) {
      emit(SummaryEvent.Failed(SummaryFailure.GENERATION_FAILED))
      return@flow
    }
    val markdown = if (request.sources.size == 1) TEST_SUMMARY_MARKDOWN else {
      request.sources.mapIndexed { index, source ->
        SourceSummaryMarkdown.heading(index + 1, source.title, request.language) +
          "\n\n- Deterministic device-test source " + (index + 1) + "."
      }.joinToString("\n\n")
    }
    emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
    emit(SummaryEvent.Delta(markdown))
    if (invocationOutcome == SummaryTestOutcome.PAUSED ||
      request.sources.any { it.title == "Slow summary" }) awaitCancellation()
    emit(SummaryEvent.Completed(markdown, firstTokenMillis = 0, elapsedMillis = 0))
  }
}
