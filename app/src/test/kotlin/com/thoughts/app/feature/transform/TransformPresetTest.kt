package com.thoughts.app.feature.transform

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransformPresetTest {

  @Test
  fun idsAreStableAndMatchTheAiJobContract() {
    assertEquals(
      listOf("summarize", "key_insights", "action_items", "timeline", "generate_note"),
      TransformPreset.entries.map { it.id },
    )
  }

  @Test
  fun fromIdRoundTripsEveryEntry() {
    TransformPreset.entries.forEach { preset ->
      assertEquals(preset, TransformPreset.fromId(preset.id))
    }
  }

  @Test
  fun unknownIdReturnsNull() {
    assertNull(TransformPreset.fromId("nope"))
    assertNull(TransformPreset.fromId(""))
  }

  @Test
  fun defaultIsSummarize() {
    assertEquals(TransformPreset.SUMMARIZE, TransformPreset.DEFAULT)
  }
}
