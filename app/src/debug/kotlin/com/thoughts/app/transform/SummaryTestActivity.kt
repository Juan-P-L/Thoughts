package com.thoughts.app.transform

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.thoughts.app.ThoughtsApp
import com.thoughts.app.ai.prompting.SourceSummaryMarkdown
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.ui.theme.ThoughtsTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import java.util.concurrent.CopyOnWriteArrayList

const val TEST_SUMMARY_MARKDOWN = "## Test summary\n\n- Deterministic device-test result"

/** Non-exported debug-only host; release builds do not contain this class or its fake. */
class SummaryTestActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
    // Supply the fake on every creation, including activity recreation, before prompt creation.
    setContent { ThoughtsTheme { ThoughtsApp(summaryGenerator = DeviceSummaryGenerator, libraryReindexer = com.thoughts.app.settings.DeviceLibraryReindexer) } }
  }
}

/**
 * Records every request so device tests can assert the language each execution was started with.
 * The app process owns the singleton, so tests clear [requests] in `@Before`.
 */
object DeviceSummaryGenerator : SelectionSummaryGenerator {
  val requests = CopyOnWriteArrayList<SummaryRequest>()

  override fun generate(request: SummaryRequest) = flow {
    requests += request
    val markdown = if (request.sources.size == 1) TEST_SUMMARY_MARKDOWN else {
      request.sources.mapIndexed { index, source ->
        SourceSummaryMarkdown.heading(index + 1, source.title, request.language) +
          "\n\n- Deterministic device-test source " + (index + 1) + "."
      }.joinToString("\n\n")
    }
    emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
    emit(SummaryEvent.Delta(markdown))
    if (request.sources.any { it.title == "Slow summary" }) awaitCancellation()
    emit(SummaryEvent.Completed(markdown, firstTokenMillis = 0, elapsedMillis = 0))
  }
}
