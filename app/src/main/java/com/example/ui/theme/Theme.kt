package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val TradeDeskColorScheme =
  darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = EmeraldOnPrimary,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = EmeraldOnContainer,
    secondary = CyanMail,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanContainer,
    onSecondaryContainer = CyanOnContainer,
    background = ObsidianBg,
    onBackground = SlateTextPrimary,
    surface = TerminalSurface,
    onSurface = SlateTextPrimary,
    surfaceVariant = TerminalSurfaceElevated,
    onSurfaceVariant = SlateTextSecondary,
    outline = TerminalBorder,
    error = AlertRed,
    errorContainer = AlertRedContainer,
    onErrorContainer = AlertRedOnContainer,
  )

@Composable
fun TradeDeskTheme(content: @Composable () -> Unit) {
  MaterialTheme(
    colorScheme = TradeDeskColorScheme,
    typography = Typography,
    content = content,
  )
}
