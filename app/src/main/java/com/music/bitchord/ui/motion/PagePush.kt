package com.music.bitchord.ui.motion

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import com.music.bitchord.data.settings.MotionMode

/** How long the page under a push takes to dim, and how far. Same as Settings' categories. */
private const val PUSH_DIM_MS = 300
private const val PUSH_UNDER_ALPHA = 0.25f

/**
 * Apple's navigation push for a page inside a page: the new page slides in
 * whole over the one before, which drifts a third to the left and dims; Back
 * runs it in reverse with the leaving page kept on top.
 */
internal fun pagePush(mode: MotionMode, back: Boolean): ContentTransform {
    val slide = MotionSpec.page(mode)
    val dim = AppMotion.tween<Float>(mode, fullMs = PUSH_DIM_MS)
    return if (!back) {
        slideInHorizontally(slide) { it } togetherWith (
            slideOutHorizontally(slide) { -it / 3 } + fadeOut(dim, targetAlpha = PUSH_UNDER_ALPHA)
            )
    } else {
        (slideInHorizontally(slide) { -it / 3 } + fadeIn(dim, initialAlpha = PUSH_UNDER_ALPHA)) togetherWith
            slideOutHorizontally(slide) { it }
    }.apply { targetContentZIndex = if (back) -1f else 1f }
}
