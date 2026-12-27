package com.music.bitchord.playback.audio

import android.media.AudioTimestamp
import android.media.AudioTrack

/**
 * What of a player's sound is heard at this very moment, from the audio track's own clock.
 *
 * The player's position is right once it plays, but not in its first second: Media3 estimates it from the buffers
 * until the track's timestamps have settled, and on the POCO that was up to 0.29 s off (recorded, 2026-12-27).
 * Two versions of a song started side by side by those numbers were that far apart.
 */
class TrackClock {
    @Volatile var track: AudioTrack? = null

    /** Counts the seeks: whoever waits for the first sample after one must not take the one before it. */
    @Volatile var flushes = 0
        private set
    @Volatile private var firstUs = Long.MIN_VALUE

    /** Where the song that is being written begins on the player's own time line. */
    @Volatile var songStartsUs = RENDERER_START_US

    /** The place in the song of the first sample handed over since the last seek, in ms; null until there is one. */
    val firstMs: Double? get() = firstUs.takeIf { it != Long.MIN_VALUE }?.let { songMs(it) }

    fun songMs(presentationTimeUs: Long): Double = (presentationTimeUs - songStartsUs) / 1000.0

    fun flushed() {
        firstUs = Long.MIN_VALUE
        flushes++
    }

    fun wrote(presentationTimeUs: Long) {
        if (firstUs == Long.MIN_VALUE) firstUs = presentationTimeUs
    }

    /** The place in the song being heard, in ms, or null while the track has no timestamp yet. Plain speed only. */
    fun heardMs(): Double? {
        val first = firstMs ?: return null
        val track = track ?: return null
        val stamp = AudioTimestamp()
        val rate = runCatching { track.sampleRate.takeIf { track.getTimestamp(stamp) } }.getOrNull() ?: return null
        if (stamp.framePosition <= 0 || rate <= 0) return null
        return at(first, stamp.framePosition, stamp.nanoTime, System.nanoTime(), rate)
    }

    internal companion object {
        /** Media3 counts a player's time from here (`MediaPeriodQueue.INITIAL_RENDERER_POSITION_OFFSET_US`), until it says otherwise. */
        const val RENDERER_START_US = 1_000_000_000_000L

        /** [frame] was heard at [frameNanos]; what is heard at [nowNanos] of a track that began with [firstMs]. */
        fun at(firstMs: Double, frame: Long, frameNanos: Long, nowNanos: Long, rate: Int): Double =
            firstMs + frame * 1000.0 / rate + (nowNanos - frameNanos) / 1e6
    }
}
