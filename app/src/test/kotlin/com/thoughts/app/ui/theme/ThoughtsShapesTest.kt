package com.thoughts.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Test

/** Guards the DESIGN.md corner radii so the shape scale does not drift silently. */
class ThoughtsShapesTest {

  @Test
  fun shapeScaleMatchesDesignTokens() {
    assertEquals(RoundedCornerShape(8.dp), ThoughtsShapes.small)
    assertEquals(RoundedCornerShape(16.dp), ThoughtsShapes.medium)
    assertEquals(RoundedCornerShape(24.dp), ThoughtsShapes.large)
    assertEquals(RoundedCornerShape(32.dp), ThoughtsShapes.extraLarge)
  }
}
