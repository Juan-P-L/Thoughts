package com.thoughts.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val LightColorScheme = lightColorScheme(
  primary = PrimaryLight,
  onPrimary = OnPrimaryLight,
  primaryContainer = PrimaryContainerLight,
  onPrimaryContainer = OnPrimaryContainerLight,
  secondary = SecondaryLight,
  // Material components such as NavigationBar default to the secondary container pair. DESIGN.md has
  // no separate secondary container colour; it assigns the selected/filled state to the primary
  // container pair, so reuse those tokens instead of exposing Material's default purple palette.
  secondaryContainer = PrimaryContainerLight,
  onSecondaryContainer = OnPrimaryContainerLight,
  tertiary = TertiaryLight,
  onTertiary = OnTertiaryLight,
  background = BackgroundLight,
  onBackground = OnSurfaceLight,
  surface = SurfaceLight,
  onSurface = OnSurfaceLight,
  surfaceContainerLow = SurfaceContainerLowLight,
  surfaceContainer = SurfaceContainerLight,
  surfaceContainerHigh = SurfaceContainerHighLight,
  onSurfaceVariant = OnSurfaceVariantLight,
  outline = OutlineLight,
  outlineVariant = OutlineVariantLight,
  error = ErrorLight,
  onError = OnErrorLight,
)

private val DarkColorScheme = darkColorScheme(
  primary = PrimaryDark,
  onPrimary = OnPrimaryDark,
  primaryContainer = PrimaryContainerDark,
  onPrimaryContainer = OnPrimaryContainerDark,
  secondary = SecondaryDark,
  // Reuse the emerald container pair, as in the light scheme: DESIGN.md reserves the selected state
  // for primary tokens and defines no separate secondary container colour.
  secondaryContainer = PrimaryContainerDark,
  onSecondaryContainer = OnPrimaryContainerDark,
  tertiary = TertiaryDark,
  onTertiary = OnTertiaryDark,
  background = BackgroundDark,
  surface = SurfaceDark,
  surfaceContainerLow = SurfaceContainerLowDark,
  surfaceContainer = SurfaceContainerDark,
  surfaceContainerHigh = SurfaceContainerHighDark,
  onSurface = OnSurfaceDark,
  onSurfaceVariant = OnSurfaceVariantDark,
  outline = OutlineDark,
  outlineVariant = OutlineVariantDark,
  error = ErrorDark,
  onError = OnErrorDark,
)

/**
 * App theme. Dynamic color is intentionally disabled: DESIGN.md defines a fixed calm palette so the
 * app looks the same on every device.
 */
@Composable
fun ThoughtsTheme(darkTheme: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
    typography = ThoughtsTypography,
    shapes = ThoughtsShapes,
    content = content,
  )
}
