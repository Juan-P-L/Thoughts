package com.thoughts.app.ai.inference

import com.google.ai.edge.litertlm.ConversationConfig

/** Debug-only opt-in test seam. No observer is installed during ordinary app use; nothing is logged. */
object NativeLlmTestObserver {
  @Volatile var onCall: ((String, ConversationConfig, String?) -> Unit)? = null
  fun record(stage: String, configuration: ConversationConfig, prompt: String? = null) {
    onCall?.invoke(stage, configuration, prompt)
  }
}
