package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisCyan,
    onPrimary = Color(0xFF04252D),
    primaryContainer = Color(0xFF0A3A47),
    onPrimaryContainer = Color(0xFFB8F4FF),
    secondary = JarvisElectricBlue,
    onSecondary = Color(0xFF06253B),
    secondaryContainer = Color(0xFF123B57),
    onSecondaryContainer = Color(0xFFD7EDFF),
    tertiary = JarvisEmerald,
    onTertiary = Color(0xFF052E22),
    background = JarvisNavyDeep,
    onBackground = Color(0xFFE6EDF6),
    surface = JarvisSurfaceDark,
    onSurface = Color(0xFFE6EDF6),
    surfaceVariant = JarvisSurfaceElevated,
    onSurfaceVariant = Color(0xFF9BAEC4),
    outline = JarvisBorderSubtle,
    outlineVariant = JarvisBorderHighlight,
    error = JarvisCrimson,
    onError = Color(0xFF3B0710)
)

private val JarvisLightColorScheme = lightColorScheme(
    primary = JarvisLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7EBFF),
    onPrimaryContainer = Color(0xFF002B45),
    secondary = Color(0xFF2563EB),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE3EDFF),
    onSecondaryContainer = Color(0xFF153A6B),
    tertiary = Color(0xFF059669),
    onTertiary = Color.White,
    background = JarvisLightBackground,
    onBackground = Color(0xFF0F172A),
    surface = JarvisLightSurface,
    onSurface = Color(0xFF0F172A),
    surfaceVariant = JarvisLightSurfaceVariant,
    onSurfaceVariant = Color(0xFF526277),
    outline = JarvisLightBorder,
    outlineVariant = Color(0xFFE2E8F0),
    error = JarvisCrimson,
    onError = Color.White
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp)
)

@Composable
fun JarvisTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) JarvisDarkColorScheme else JarvisLightColorScheme

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = JarvisShapes,
            content = content
        )
    }
}
