package com.thoughts.app.ai.download

/** Debug test seam; release exposes no callback or retained request data. */
object ModelPackHttpTestObserver {
  @Volatile var onRequest: (() -> Unit)? = null
  fun beforeRequest() { onRequest?.invoke() }
}
