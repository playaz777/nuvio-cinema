package com.nuvio.tv.ui.navigation

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import com.nuvio.tv.ui.theme.NuvioMotion

/**
 * Page changes start at full speed and ease out, so the new page is readable early. The old page leaves
 * sooner than the new one arrives, which also shortens the time both full-screen layers are blended.
 */
internal object PageTransitions {
    private const val IN_MS = 240
    private const val OUT_MS = 150
    private val easing = NuvioMotion.tokens.easings.decelerate

    val enter = fadeIn(tween(IN_MS, easing = easing))
    val exit = fadeOut(tween(OUT_MS, easing = easing))

    /** The page underneath stays opaque for as long as the page on top is fading. */
    val covered = fadeOut(tween(IN_MS), targetAlpha = 1f)
    val revealed = fadeIn(tween(OUT_MS), initialAlpha = 1f)
}
