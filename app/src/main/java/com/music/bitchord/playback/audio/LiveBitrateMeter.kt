package com.music.bitchord.playback.audio

/**
 * The encoded bitrate of the second of music being heard right now.
 *
 * Every compressed packet handed to a decoder is noted with its timestamp and
 * size, and the renderer says where the playhead is in the same timebase. The
 * figure is the bytes of the packets the last second covers over the time they
 * cover: a measurement, for any codec, with nothing taken from a container's or
 * a source's claim. [MeasuredBitrateMeter] is the average of what has been
 * downloaded, and has no answer until a load has finished.
 *
 * One per player. Written from the playback and decoder threads, read from the UI.
 */
class LiveBitrateMeter {
    private val timesUs = LongArray(CAPACITY)
    private val sizes = IntArray(CAPACITY)
    private var head = 0
    private var count = 0
    private var playheadUs = UNSET

    /** A packet of [bytes] whose audio starts at [timeUs]. */
    @Synchronized
    fun onPacket(timeUs: Long, bytes: Int) {
        if (bytes <= 0) return
        // Time runs backwards only across a seek, and what was decoded before
        // it would otherwise be counted twice.
        if (count > 0 && timeUs < time(count - 1)) count = 0
        if (count == CAPACITY) dropFirst()
        val slot = (head + count) % CAPACITY
        timesUs[slot] = timeUs
        sizes[slot] = bytes
        count++
    }

    @Synchronized
    fun onPlayhead(positionUs: Long) {
        playheadUs = positionUs
        while (count > 2 && time(1) < positionUs - 2 * WINDOW_US) dropFirst()
    }

    /** Null until enough has been decoded to say. */
    @Synchronized
    fun kbps(): Int? {
        if (playheadUs == UNSET || count < 2) return null
        // At the very start of a song the second ahead stands in for the one behind.
        val fromUs = maxOf(playheadUs - WINDOW_US, time(0))
        var first = 0
        while (first + 1 < count && time(first + 1) <= fromUs) first++
        var last = first
        var bytes = 0L
        while (last + 1 < count && time(last) < fromUs + WINDOW_US) {
            bytes += sizes[(head + last) % CAPACITY]
            last++
        }
        val spanUs = time(last) - time(first)
        // A jump in the timeline is a seek forward, not a second of music.
        if (spanUs < MIN_SPAN_US || spanUs > MAX_SPAN_US) return null
        return ((bytes * 8_000 + spanUs / 2) / spanUs).toInt().takeIf { it > 0 }
    }

    private fun time(index: Int) = timesUs[(head + index) % CAPACITY]

    private fun dropFirst() {
        head = (head + 1) % CAPACITY
        count--
    }

    companion object {
        /** The meter of the player being heard. */
        @Volatile
        var active: LiveBitrateMeter? = null

        private const val CAPACITY = 4096
        private const val UNSET = Long.MIN_VALUE
        private const val WINDOW_US = 1_000_000L
        private const val MIN_SPAN_US = 200_000L
        private const val MAX_SPAN_US = 3_000_000L
    }
}
