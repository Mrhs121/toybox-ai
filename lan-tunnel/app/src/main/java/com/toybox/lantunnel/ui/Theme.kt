package com.toybox.lantunnel.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val BgDark = Color(0xFF0B1120)
val SurfaceCard = Color(0xFF131C31)
val SurfaceElevated = Color(0xFF1B2640)
val BorderSubtle = Color(0xFF263352)
val AccentCyan = Color(0xFF38BDF8)
val AccentTeal = Color(0xFF22D3EE)
val StatusGreen = Color(0xFF22C55E)
val StatusAmber = Color(0xFFF59E0B)
val StatusRed = Color(0xFFEF4444)
val TextPrimary = Color(0xFFF1F5F9)
val TextSecondary = Color(0xFF94A3B8)

private val LanTunnelColorScheme = darkColorScheme(
    primary = AccentCyan,
    onPrimary = Color(0xFF04131E),
    secondary = AccentTeal,
    background = BgDark,
    onBackground = TextPrimary,
    surface = SurfaceCard,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    outline = BorderSubtle,
    error = StatusRed,
)

@Composable
fun LanTunnelTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LanTunnelColorScheme,
        content = content,
    )
}
