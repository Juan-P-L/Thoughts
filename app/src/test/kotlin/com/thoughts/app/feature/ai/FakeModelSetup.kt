package com.thoughts.app.feature.ai

import com.thoughts.app.domain.model.ModelPackDownloadStatus
import com.thoughts.app.domain.setup.ModelSetup
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Records setup commands and lets the test drive the session status. */
class FakeModelSetup : ModelSetup {
  override val status = MutableStateFlow<ModelPackDownloadStatus>(ModelPackDownloadStatus.Idle)
  override val sessionActive = MutableStateFlow(false)

  var downloadAllCalls: Int = 0
    private set
  var cancelCalls: Int = 0
    private set

  override fun downloadAll() {
    downloadAllCalls += 1
  }

  override fun cancel() {
    cancelCalls += 1
  }
}
