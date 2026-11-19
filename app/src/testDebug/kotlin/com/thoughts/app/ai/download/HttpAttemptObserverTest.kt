package com.thoughts.app.ai.download

import com.thoughts.app.domain.download.ModelPackHttpRequest
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class HttpAttemptObserverTest {
  @Test fun requestIsObservedAndRejectedBeforeUrlOrConnectionCreation() = runTest {
    var attempts = 0
    class Rejected : RuntimeException()
    ModelPackHttpTestObserver.onRequest = { attempts++; throw Rejected() }
    try {
      try {
        HttpUrlConnectionModelPackHttpClient().execute(ModelPackHttpRequest("not even a valid URL"))
        fail("Observer must reject before connection setup")
      } catch (_: Rejected) { assertEquals(1, attempts) }
    } finally { ModelPackHttpTestObserver.onRequest = null }
  }
}
