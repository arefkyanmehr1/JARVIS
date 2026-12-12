package com.example.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R

/**
 * The official JARVIS logo, bundled with the app as a static image.
 * Kept as a small composable wrapper so callers don't depend on the resource id.
 */
@Composable
fun JarvisLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    animateLights: Boolean = false,
    showBackdrop: Boolean = false
) {
    Image(
        painter = painterResource(R.drawable.jarvis_logo),
        contentDescription = "JARVIS",
        modifier = modifier.size(size),
        contentScale = ContentScale.Fit
    )
}
