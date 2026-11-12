package com.thoughts.app.transform

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.thoughts.app.ThoughtsApp
import com.thoughts.app.domain.ai.SelectionSummaryGenerator
import com.thoughts.app.domain.ai.SummaryEvent
import com.thoughts.app.domain.ai.SummaryPhase
import com.thoughts.app.domain.ai.SummaryRequest
import com.thoughts.app.ui.theme.ThoughtsTheme
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow

const val TEST_SUMMARY_MARKDOWN = "## Test summary\n\n- Deterministic device-test result"

/** Non-exported debug-only host; release builds do not contain this class or its fake. */
class SummaryTestActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
    // Supply the fake on every creation, including activity recreation, before prompt creation.
    setContent { ThoughtsTheme { ThoughtsApp(summaryGenerator = DeviceSummaryGenerator()) } }
  }
}

private class DeviceSummaryGenerator : SelectionSummaryGenerator {
  override fun generate(request: SummaryRequest) = flow {
    emit(SummaryEvent.Stage(SummaryPhase.WRITING_FINAL))
    emit(SummaryEvent.Delta(TEST_SUMMARY_MARKDOWN))
    if (request.sources.any { it.title == "Slow summary" }) awaitCancellation()
    emit(SummaryEvent.Completed(TEST_SUMMARY_MARKDOWN, firstTokenMillis = 0, elapsedMillis = 0))
  }
}
