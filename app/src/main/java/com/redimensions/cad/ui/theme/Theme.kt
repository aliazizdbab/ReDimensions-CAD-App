package com.redimensions.cad.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val CadCyan = Color(0xFF38BDF8)
val CadAmber = Color(0xFFF59E0B)
val CadEmerald = Color(0xFF10B981)
val CadRose = Color(0xFFF43F5E)
val CadSlateBg = Color(0xFF0B1120)
val CadSlateSurface = Color(0xFF131C31)
val CadSlateSurfaceVariant = Color(0xFF1E293B)

private val DarkColorScheme = darkColorScheme(
    primary = CadCyan,
    onPrimary = Color(0xFF031926),
    secondary = CadAmber,
    onSecondary = Color(0xFF1F1200),
    tertiary = CadEmerald,
    background = CadSlateBg,
    onBackground = Color(0xFFF1F5F9),
    surface = CadSlateSurface,
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = CadSlateSurfaceVariant,
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF334155),
    error = CadRose
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF0284C7),
    onPrimary = Color.White,
    secondary = Color(0xFFD97706),
    onSecondary = Color.White,
    tertiary = Color(0xFF059669),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color.White,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFE2E8F0),
    onSurfaceVariant = Color(0xFF475569),
    outline = Color(0xFFCBD5E1),
    error = Color(0xFFE11D48)
)

@Composable
fun ReDimensionsTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme,
        content = content
    )
}
