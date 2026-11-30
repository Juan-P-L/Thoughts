package com.thoughts.app.offline

import androidx.test.platform.app.InstrumentationRegistry

/** Explicitly loaded only in a disposable opted-in instrumentation process. */
object NativeNetworkGuard {
  fun load() {
    val context = InstrumentationRegistry.getInstrumentation().context
    System.load("${context.applicationInfo.sourceDir}!/lib/x86_64/libthoughts_network_guard.so")
  }
  external fun prepare(): Int
  external fun install(): String
  external fun attempt(mode: Int)
}
