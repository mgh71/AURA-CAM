package com.auracam.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object AuraColors {
    val Navy = Color(0xFF0B1220)
    val Panel = Color(0xFF131C2E)
    val PanelHigh = Color(0xFF1B2740)
    val Accent = Color(0xFF3B82F6)
    val AccentSoft = Color(0xFF1E3A6B)
    val Good = Color(0xFF34D399)
    val Warn = Color(0xFFF59E0B)
    val Bad = Color(0xFFF87171)
    val TextHigh = Color(0xFFE6ECF8)
    val TextLow = Color(0xFF93A0B8)
}

private val Dark = darkColorScheme(
    primary = AuraColors.Accent,
    onPrimary = Color.White,
    primaryContainer = AuraColors.AccentSoft,
    onPrimaryContainer = AuraColors.TextHigh,
    background = AuraColors.Navy,
    onBackground = AuraColors.TextHigh,
    surface = AuraColors.Panel,
    onSurface = AuraColors.TextHigh,
    surfaceVariant = AuraColors.PanelHigh,
    onSurfaceVariant = AuraColors.TextLow,
    error = AuraColors.Bad,
)

@Composable
fun AuraTheme(content: @Composable () -> Unit) {
    // Designed as a dark camera-control console.
    MaterialTheme(colorScheme = Dark, content = content)
}
