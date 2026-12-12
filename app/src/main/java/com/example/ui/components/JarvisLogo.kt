package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.JarvisArmorBlack
import com.example.ui.theme.JarvisCyan
import com.example.ui.theme.JarvisGold
import com.example.ui.theme.JarvisGoldLight
import com.example.ui.theme.JarvisRed
import com.example.ui.theme.JarvisRedBright
import com.example.ui.theme.JarvisRedDark

/**
 * Vector JARVIS logo drawn directly in Compose: red armored shell, gold frame
 * and circuit traces, with three softly blinking gold lights and a cyan HUD
 * accent. No bitmap asset needed, so it stays sharp at every size.
 */
@Composable
fun JarvisLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    animateLights: Boolean = true,
    showBackdrop: Boolean = false
) {
    val transition = rememberInfiniteTransition(label = "jarvis_logo_lights")
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "light_pulse"
    )

    Canvas(modifier = modifier.size(size)) {
        val w = size.toPx()
        val h = w
        val pad = w * 0.06f
        val redPaint = Brush.linearGradient(
            colors = listOf(JarvisRedBright, JarvisRed, JarvisRedDark),
            start = Offset(pad, pad),
            end = Offset(w - pad, h - pad)
        )
        val goldPaint = Brush.linearGradient(
            colors = listOf(JarvisGoldLight, JarvisGold),
            start = Offset(pad, h * 0.25f),
            end = Offset(w - pad, h * 0.8f)
        )

        if (showBackdrop) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(JarvisRed.copy(alpha = 0.28f), Color.Transparent),
                    center = Offset(w / 2f, h / 2f),
                    radius = w * 0.55f
                ),
                radius = w * 0.52f,
                center = Offset(w / 2f, h / 2f)
            )
        }

        // Armored shell
        val shell = Path().apply {
            moveTo(w * 0.16f, h * 0.34f)
            quadraticBezierTo(w * 0.28f, h * 0.12f, w * 0.56f, h * 0.16f)
            quadraticBezierTo(w * 0.84f, h * 0.20f, w * 0.88f, h * 0.48f)
            quadraticBezierTo(w * 0.90f, h * 0.74f, w * 0.60f, h * 0.82f)
            quadraticBezierTo(w * 0.28f, h * 0.88f, w * 0.14f, h * 0.66f)
            close()
        }
        drawPath(shell, brush = redPaint)
        drawPath(shell, color = JarvisGold, style = Stroke(width = w * 0.035f))

        // Inner smoked lens
        drawRoundRect(
            color = JarvisArmorBlack.copy(alpha = 0.72f),
            topLeft = Offset(w * 0.22f, h * 0.34f),
            size = androidx.compose.ui.geometry.Size(w * 0.56f, h * 0.30f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.10f)
        )

        // Gold orbital ring
        drawArc(
            brush = goldPaint,
            startAngle = 20f,
            sweepAngle = 250f,
            useCenter = false,
            topLeft = Offset(w * 0.08f, h * 0.20f),
            size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.62f),
            style = Stroke(width = w * 0.035f)
        )

        // Circuit traces on the right
        for (i in 0..2) {
            val y = h * (0.30f + i * 0.16f)
            drawLine(
                brush = goldPaint,
                start = Offset(w * 0.70f, y),
                end = Offset(w * 0.90f, y),
                strokeWidth = w * 0.025f
            )
            drawCircle(
                brush = goldPaint,
                radius = w * 0.035f,
                center = Offset(w * 0.92f, y)
            )
        }

        // Three blinking gold lights
        val lightY = h * 0.49f
        for (i in 0..2) {
            val x = w * (0.36f + i * 0.14f)
            val alpha = if (animateLights) pulse else 1f
            drawCircle(
                color = JarvisGoldLight.copy(alpha = 0.22f * alpha),
                radius = w * 0.075f,
                center = Offset(x, lightY)
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, JarvisGoldLight, JarvisGold),
                    center = Offset(x, lightY),
                    radius = w * 0.05f
                ),
                radius = w * 0.045f,
                center = Offset(x, lightY)
            )
        }

        // Neon HUD glint
        drawLine(
            color = JarvisCyan.copy(alpha = if (animateLights) pulse else 0.7f),
            start = Offset(w * 0.18f, h * 0.72f),
            end = Offset(w * 0.56f, h * 0.78f),
            strokeWidth = w * 0.012f
        )
    }
}
