package com.thoughts.app.ai.inference

import com.google.ai.edge.litertlm.ConversationConfig

/** Release has no observer state, callback or content persistence. */
internal object NativeLlmTestObserver {
  @Suppress("UNUSED_PARAMETER")
  fun record(stage: String, configuration: ConversationConfig, prompt: String? = null) = Unit
}
