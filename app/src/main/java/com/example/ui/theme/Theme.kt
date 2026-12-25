package com.example.ui.theme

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
    tertiary = JarvisGoldDark,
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
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(26.dp)
)

@Composable
fun JarvisTheme(
    darkTheme: Boolean = false,
    iron: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        iron -> JarvisDarkColorScheme.copy(primary = Color(0xFFFF7F6F), onPrimary = Color(0xFF300600), secondary = Color(0xFFFFCF70), tertiary = Color(0xFF64E9FF), background=Color(0xFF100D11), surface=Color(0xFF211A20), surfaceVariant=Color(0xFF33262A), onSurfaceVariant=Color(0xFFD5C1BB))
        darkTheme -> JarvisDarkColorScheme.copy(primary = Color(0xFF93C5FD), onPrimary = Color(0xFF092343), background = Color(0xFF0C1119), surface = Color(0xFF151E2A), surfaceVariant = Color(0xFF233042), onSurface = Color(0xFFE9EFF8), onSurfaceVariant = Color(0xFFB9C9DE))
        else -> JarvisLightColorScheme
    }

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = Typography,
            shapes = JarvisShapes,
            content = content
        )
    }
}
