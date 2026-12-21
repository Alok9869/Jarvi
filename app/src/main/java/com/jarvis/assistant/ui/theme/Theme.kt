package com.jarvis.assistant.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.jarvis.assistant.data.prefs.AccentTheme

@Immutable
data class JarvisColors(
    val primary: Color,
    val secondary: Color,
    val tertiary: Color,
    val success: Color = Color(0xFF34D399),
    val error: Color = Color(0xFFF87171),
    val warning: Color = Color(0xFFFBBF24),
    val background: Color = Color.Black,
    val panel: Color = Color(0xFF070D18),
    val panelBorder: Color = Color(0xFF15304A),
    val textPrimary: Color = Color(0xFFE6F6FF),
    val textSecondary: Color = Color(0xFF8FA9BF),
)

fun accentColors(a: AccentTheme) = when (a) {
    AccentTheme.ARC -> JarvisColors(Color(0xFF38BDF8), Color(0xFF22D3EE), Color(0xFF8B5CF6))
    AccentTheme.CYAN -> JarvisColors(Color(0xFF22D3EE), Color(0xFF5EEAD4), Color(0xFF3B82F6))
    AccentTheme.VIOLET -> JarvisColors(Color(0xFFA78BFA), Color(0xFF38BDF8), Color(0xFFE879F9), panelBorder = Color(0xFF2A2350))
    AccentTheme.EMBER -> JarvisColors(Color(0xFFFB923C), Color(0xFFFBBF24), Color(0xFFF43F5E), panelBorder = Color(0xFF3A2418))
}

val LocalJarvisColors = staticCompositionLocalOf { accentColors(AccentTheme.ARC) }

private val Mono = FontFamily.Monospace

private fun typography(c: JarvisColors) = Typography(
    displaySmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Light, fontSize = 34.sp, letterSpacing = 2.sp, color = c.textPrimary),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, letterSpacing = 0.5.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, letterSpacing = 0.3.sp),
    titleSmall = TextStyle(fontFamily = Mono, fontWeight = FontWeight.Medium, fontSize = 12.sp, letterSpacing = 1.6.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, letterSpacing = 0.5.sp),
    labelSmall = TextStyle(fontFamily = Mono, fontSize = 11.sp, letterSpacing = 1.2.sp),
)

@Composable
fun JarvisTheme(accent: AccentTheme, content: @Composable () -> Unit) {
    val c = accentColors(accent)
    val scheme = darkColorScheme(
        primary = c.primary,
        onPrimary = Color.Black,
        secondary = c.secondary,
        onSecondary = Color.Black,
        tertiary = c.tertiary,
        background = c.background,
        onBackground = c.textPrimary,
        surface = c.panel,
        onSurface = c.textPrimary,
        surfaceVariant = Color(0xFF0C1626),
        onSurfaceVariant = c.textSecondary,
        surfaceContainer = c.panel,
        surfaceContainerHigh = Color(0xFF0C1626),
        surfaceContainerHighest = Color(0xFF102036),
        surfaceContainerLow = Color(0xFF050A12),
        outline = c.panelBorder,
        outlineVariant = c.panelBorder,
        error = c.error,
        primaryContainer = c.primary.copy(alpha = 0.18f),
        onPrimaryContainer = c.textPrimary,
        secondaryContainer = c.secondary.copy(alpha = 0.18f),
        onSecondaryContainer = c.textPrimary,
    )
    CompositionLocalProvider(LocalJarvisColors provides c) {
        MaterialTheme(colorScheme = scheme, typography = typography(c), content = content)
    }
}
