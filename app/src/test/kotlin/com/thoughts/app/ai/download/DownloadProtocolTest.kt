package com.thoughts.app.ai.download

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadProtocolTest {

  @Test
  fun buildsRangeHeader() {
    assertEquals("bytes=0-", rangeHeader(0))
    assertEquals("bytes=123-", rangeHeader(123))
  }

  @Test
  fun parsesCompleteContentRange() {
    val parsed = parseContentRange("bytes 100-199/500")

    assertEquals(100L, parsed?.start)
    assertEquals(199L, parsed?.end)
    assertEquals(500L, parsed?.total)
    assertFalse(parsed!!.isUnsatisfied)
  }

  @Test
  fun parsesUnsatisfiedContentRange() {
    val parsed = parseContentRange("bytes */500")

    assertNull(parsed?.start)
    assertNull(parsed?.end)
    assertEquals(500L, parsed?.total)
    assertTrue(parsed!!.isUnsatisfied)
  }

  @Test
  fun rejectsMalformedContentRange() {
    val malformed = listOf(
      null,
      "",
      "bytes",
      "bytes 1-2",
      "bytes 1-2/",
      "bytes a-b/3",
      "bytes 5-2/10",
      "bytes */x",
      "chunks 1-2/3",
    )

    malformed.forEach { value -> assertNull("Expected null for '$value'", parseContentRange(value)) }
  }

  @Test
  fun classifiesTransientAndFatalStatuses() {
    assertTrue(isTransientHttpStatus(408))
    assertTrue(isTransientHttpStatus(429))
    assertTrue(isTransientHttpStatus(500))
    assertTrue(isTransientHttpStatus(503))
    assertFalse(isTransientHttpStatus(400))
    assertFalse(isTransientHttpStatus(404))
    assertFalse(isTransientHttpStatus(416))

    assertTrue(isFatalHttpStatus(400))
    assertTrue(isFatalHttpStatus(404))
    assertFalse(isFatalHttpStatus(416))
    assertFalse(isFatalHttpStatus(503))
    assertFalse(isFatalHttpStatus(200))
  }
}
