package com.thoughts.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

/** WCAG contrast for enabled text pairs actually used on app surfaces, including dark tag chips. */
class PaletteContrastTest {
  @Test fun enabledTextMeetsBodyContrast() {
    val pairs = listOf(
      "light primary" to (OnPrimaryLight to PrimaryLight),
      "light selected" to (OnPrimaryContainerLight to PrimaryContainerLight),
      "light AI" to (OnTertiaryLight to TertiaryLight),
      "light body" to (OnSurfaceLight to SurfaceLight),
      "light secondary text" to (OnSurfaceVariantLight to SurfaceContainerHighLight),
      "light error" to (ErrorLight to SurfaceLight),
      "dark primary" to (OnPrimaryDark to PrimaryDark),
      "dark selected" to (OnPrimaryContainerDark to PrimaryContainerDark),
      "dark AI" to (OnTertiaryDark to TertiaryDark),
      "dark body" to (OnSurfaceDark to SurfaceDark),
      "dark secondary text" to (OnSurfaceVariantDark to SurfaceContainerHighDark),
      "dark error" to (ErrorDark to SurfaceDark),
    )
    pairs.forEach { (name, pair) ->
      val ratio = contrast(pair.first, pair.second)
      assertTrue("$name contrast=$ratio, expected >=4.5", ratio >= 4.5f)
    }
  }
  private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance(); val y = b.luminance()
    return (maxOf(x,y)+0.05f)/(minOf(x,y)+0.05f)
  }
}