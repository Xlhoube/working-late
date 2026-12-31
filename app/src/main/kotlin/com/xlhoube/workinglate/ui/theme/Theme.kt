package com.xlhoube.workinglate.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CleanLightColors = lightColorScheme(
  primary = Color(0xFF18181B),
  onPrimary = Color(0xFFFFFFFF),
  primaryContainer = Color(0xFFF4F4F5),
  onPrimaryContainer = Color(0xFF18181B),
  secondary = Color(0xFF52525B),
  onSecondary = Color(0xFFFFFFFF),
  secondaryContainer = Color(0xFFF4F4F5),
  onSecondaryContainer = Color(0xFF27272A),
  background = Color(0xFFFFFFFF),
  onBackground = Color(0xFF18181B),
  surface = Color(0xFFFFFFFF),
  onSurface = Color(0xFF18181B),
  surfaceVariant = Color(0xFFF4F4F5),
  onSurfaceVariant = Color(0xFF52525B),
  outline = Color(0xFFE4E4E7),
  outlineVariant = Color(0xFFE4E4E7),
)

private val CleanDarkColors = darkColorScheme(
  primary = Color(0xFFFAFAFA),
  onPrimary = Color(0xFF18181B),
  primaryContainer = Color(0xFF27272A),
  onPrimaryContainer = Color(0xFFFAFAFA),
  secondary = Color(0xFFA1A1AA),
  onSecondary = Color(0xFF18181B),
  secondaryContainer = Color(0xFF27272A),
  onSecondaryContainer = Color(0xFFE4E4E7),
  background = Color(0xFF09090B),
  onBackground = Color(0xFFFAFAFA),
  surface = Color(0xFF09090B),
  onSurface = Color(0xFFFAFAFA),
  surfaceVariant = Color(0xFF18181B),
  onSurfaceVariant = Color(0xFFA1A1AA),
  outline = Color(0xFF27272A),
  outlineVariant = Color(0xFF27272A),
)

@Composable
fun WorkingLateTheme(
  darkTheme: Boolean = isSystemInDarkTheme(),
  content: @Composable () -> Unit,
) {
  MaterialTheme(
    colorScheme = if (darkTheme) CleanDarkColors else CleanLightColors,
    typography = Typography,
    content = content,
  )
}
