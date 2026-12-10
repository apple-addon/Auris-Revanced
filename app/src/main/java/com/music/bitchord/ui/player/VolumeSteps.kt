package com.music.bitchord.ui.player

import com.music.bitchord.data.settings.AppSettings
import kotlin.math.roundToInt

/**
 * How many steps the player's volume moves in: Audio settings > Advanced >
 * "Volume steps" if set, else "Volume Levels", else the system's own count.
 * The swipe snaps to it, the indicator counts in it, and the hardware keys
 * (where the app holds the level) move one of it per press.
 */
object VolumeSteps {
    fun effective(systemMax: Int): Int {
        val advanced = AppSettings.audiophileAudioState.value.advancedTweaks
        return when {
            advanced.volumeSteps > 0 -> advanced.volumeSteps
            advanced.volumeLevels > 0 -> advanced.volumeLevels
            else -> systemMax.coerceAtLeast(1)
        }
    }

    /** [level] on the nearest step of [steps]. */
    fun snap(level: Float, steps: Int): Float =
        if (steps <= 0) level.coerceIn(0f, 1f) else ((level.coerceIn(0f, 1f) * steps).roundToInt() / steps.toFloat())
}
