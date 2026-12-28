package com.music.bitchord.ui.components

import androidx.compose.ui.FrameRateCategory
import androidx.compose.ui.Modifier
import androidx.compose.ui.preferredFrameRate

/**
 * The screen's full speed while this moves. A tablet that showed a still page goes down to 30 pictures a second, and a
 * step back by key or by button does not wake it as a finger does: the player then went down in thirty of them
 * (2026-12-28, Tab S9).
 */
internal fun Modifier.atFullSpeed(moving: Boolean): Modifier =
    if (moving) preferredFrameRate(FrameRateCategory.High) else this
