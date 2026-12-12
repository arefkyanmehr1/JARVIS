package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * A calm, minimal JARVIS palette. The cyan family is kept as named tokens for
 * compatibility, while [JarvisAccent] follows the active light/dark theme.
 */
val JarvisCyan = Color(0xFF22D3EE)
val JarvisCyanDim = Color(0xFF0E7490)
val JarvisCyanGlow = Color(0x2222D3EE)
val JarvisElectricBlue = Color(0xFF60A5FA)
val JarvisNavyDeep = Color(0xFF070B12)
val JarvisSurfaceDark = Color(0xFF0E1623)
val JarvisSurfaceElevated = Color(0xFF162133)
val JarvisBorderSubtle = Color(0xFF1E2C40)
val JarvisBorderHighlight = Color(0xFF2A3E59)

val JarvisEmerald = Color(0xFF34D399)
val JarvisAmber = Color(0xFFFBBF24)
val JarvisCrimson = Color(0xFFFB7185)

// Light mode: clean, high-contrast, and easy on the eyes.
val JarvisLightBackground = Color(0xFFF4F7FA)
val JarvisLightSurface = Color(0xFFFFFFFF)
val JarvisLightSurfaceVariant = Color(0xFFEAF0F6)
val JarvisLightPrimary = Color(0xFF0369A1)
val JarvisLightBorder = Color(0xFFD8E2EC)

/** Theme-aware accent used by every screen instead of a fixed neon cyan. */
val JarvisAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary

/** A softer accent for surfaces, borders and icons. */
val JarvisAccentSoft: Color
    @Composable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

/** Muted text that adapts to both themes. */
val JarvisMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
