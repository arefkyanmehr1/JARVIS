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
    primary = JarvisRed,
    onPrimary = JarvisIceWhite,
    primaryContainer = JarvisRedDark,
    onPrimaryContainer = JarvisGoldLight,
    secondary = JarvisGold,
    onSecondary = JarvisArmorBlack,
    secondaryContainer = Color(0xFF3B2A0F),
    onSecondaryContainer = JarvisGoldLight,
    tertiary = JarvisCyan,
    onTertiary = JarvisArmorBlack,
    background = JarvisNavyDeep,
    onBackground = Color(0xFFFFF0E0),
    surface = JarvisSurfaceDark,
    onSurface = Color(0xFFFFF0E0),
    surfaceVariant = JarvisSurfaceElevated,
    onSurfaceVariant = Color(0xFFA99A91),
    outline = JarvisBorderSubtle,
    outlineVariant = JarvisBorderHighlight,
    error = JarvisCrimson,
    onError = Color(0xFF3B0710)
)

private val JarvisLightColorScheme = lightColorScheme(
    primary = JarvisLightPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFD9D6),
    onPrimaryContainer = JarvisRedDark,
    secondary = JarvisGoldDark,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF6E2B8),
    onSecondaryContainer = Color(0xFF4A2C05),
    tertiary = JarvisCyanDim,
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
