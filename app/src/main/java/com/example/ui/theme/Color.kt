package com.example.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/**
 * A calm, minimal JARVIS palette. The cyan family is kept as named tokens for
 * compatibility, while [JarvisAccent] follows the active light/dark theme.
 */
// Iron Man / JARVIS identity palette
val JarvisRedBright = Color(0xFFFF5145)
val JarvisRed = Color(0xFFB5121B)
val JarvisRedDark = Color(0xFF570810)
val JarvisGoldLight = Color(0xFFFFF2A6)
val JarvisGold = Color(0xFFE8AE35)
val JarvisGoldDark = Color(0xFF9B5A12)
val JarvisIceWhite = Color(0xFFFFF0A0)
val JarvisCyan = Color(0xFF00DFFF)
val JarvisElectricBlue = Color(0xFF16BFEA)
val JarvisArmorBlack = Color(0xFF151016)
val JarvisLensSmoke = Color(0xFF182536)
val JarvisGunMetal = Color(0xFF34343B)

// Legacy aliases kept for compatibility
val JarvisCyanDim = Color(0xFF0E7490)
val JarvisCyanGlow = Color(0x2200DFFF)
val JarvisNavyDeep = Color(0xFF100D10)
val JarvisSurfaceDark = Color(0xFF1C171A)
val JarvisSurfaceElevated = Color(0xFF2A2226)
val JarvisBorderSubtle = Color(0xFF3A2E32)
val JarvisBorderHighlight = Color(0xFF5A3F36)
val JarvisEmerald = Color(0xFF34D399)
val JarvisAmber = JarvisGold
val JarvisCrimson = JarvisRedBright

// Light mode: warm parchment and metal, still tied to the logo.
val JarvisLightBackground = Color(0xFFFBF7F2)
val JarvisLightSurface = Color(0xFFFFFFFF)
val JarvisLightSurfaceVariant = Color(0xFFF3E9DC)
val JarvisLightPrimary = JarvisRed
val JarvisLightBorder = Color(0xFFE3D3C8)

/** Theme-aware accent used by every screen instead of a fixed neon cyan. */
val JarvisAccent: Color
    @Composable get() = MaterialTheme.colorScheme.primary

/** A softer accent for surfaces, borders and icons. */
val JarvisAccentSoft: Color
    @Composable get() = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)

/** Muted text that adapts to both themes. */
val JarvisMuted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant
