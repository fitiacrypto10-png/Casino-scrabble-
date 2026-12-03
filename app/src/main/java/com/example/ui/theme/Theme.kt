package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val CasinoDarkColorScheme =
  darkColorScheme(
    primary = ChampagneGold,
    onPrimary = ObsidianVoid,
    primaryContainer = DeepBronze,
    onPrimaryContainer = WarmIvory,
    secondary = RoyalEmerald,
    onSecondary = ObsidianVoid,
    secondaryContainer = CasinoSlateElevated,
    onSecondaryContainer = WarmIvory,
    tertiary = VelvetRuby,
    onTertiary = Color.White,
    background = ObsidianVoid,
    onBackground = WarmIvory,
    surface = VelvetNight,
    onSurface = WarmIvory,
    surfaceVariant = CasinoSlate,
    onSurfaceVariant = MutedChampagne,
    outline = GoldOutline,
    error = VelvetRuby,
    onError = Color.White,
  )

@Composable
fun MadaMatchTheme(content: @Composable () -> Unit) {
  MaterialTheme(colorScheme = CasinoDarkColorScheme, typography = Typography, content = content)
}
