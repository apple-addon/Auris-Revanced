package com.music.bitchord.playback.audio

/**
 * The output sample rate for a track, from the active output profile:
 *
 * - a fixed rate: that rate;
 * - the app-wide "follow the song's rate", on an output Android mixes: the song's
 *   own rate, always. The profile's list of rates stops at 48 kHz there, and a
 *   96 kHz song was turned down to it;
 * - Follow Track: the track's own rate when it is allowed and the device
 *   takes it, otherwise the next higher allowed+supported rate (with
 *   Base-Rate Synchronous Scaling, an integer multiple of the track's
 *   44.1/48 kHz family first), otherwise the highest one available;
 * - Auto: the configured SoX target when one is set, else the track's rate.
 */
object OutputRateResolver {
    const val FOLLOW_TRACK = -1

    fun resolve(
        trackRateHz: Int,
        choiceHz: Int,
        followTrackForced: Boolean,
        allowedHz: List<Int>,
        supportedHz: List<Int>?,
        baseRateSync: Boolean,
        autoTargetHz: Int,
    ): Int {
        if (trackRateHz <= 0) return trackRateHz
        if (followTrackForced && supportedHz == null) return trackRateHz
        val follow = followTrackForced || choiceHz == FOLLOW_TRACK
        if (!follow) {
            return when {
                choiceHz > 0 -> choiceHz
                autoTargetHz > 0 -> autoTargetHz
                else -> trackRateHz
            }
        }
        val usable = allowedHz.filter { supportedHz == null || it in supportedHz }.distinct().sorted()
        if (usable.isEmpty()) return trackRateHz
        if (trackRateHz in usable) return trackRateHz
        if (baseRateSync) {
            val family = if (trackRateHz % 11_025 == 0) 44_100 else if (trackRateHz % 8_000 == 0) 48_000 else 0
            if (family > 0) {
                usable.firstOrNull { it >= trackRateHz && it % family == 0 }?.let { return it }
            }
        }
        return usable.firstOrNull { it >= trackRateHz } ?: usable.last()
    }
}
