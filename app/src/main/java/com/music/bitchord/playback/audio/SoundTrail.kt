package com.music.bitchord.playback.audio

import androidx.media3.common.C
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.sqrt

/**
 * How loud the bass and the treble of a player's sound were, millisecond by millisecond, over its last seconds and
 * at the places in the song its decoder names. Two versions of a song share no waveform, but every note begins in
 * both: that is what [VersionShift][com.music.bitchord.playback.smart.VersionShift] lines them up by.
 *
 * Written on the playback thread before anything is done to the sound; a few operations a sample. Read elsewhere,
 * a little behind what is being written.
 */
class SoundTrail {
    private val low = DoubleArray(SIZE)
    private val high = DoubleArray(SIZE)
    @Volatile private var firstMs = 0L
    @Volatile private var lastMs = -1L

    private var nextMs = 0L
    private var endMs = Double.NaN
    private var bass = 0.0
    private var sumLow = 0.0
    private var sumHigh = 0.0

    fun clear() {
        lastMs = -1L
        endMs = Double.NaN
    }

    /** Whether all of [fromMs] to [toMs] is there. */
    fun holds(fromMs: Long, toMs: Long): Boolean = toMs <= lastMs && fromMs >= max(firstMs, lastMs - SIZE + SPARE)

    /** [buffer], from its position on, is the song from [atMs]. The buffer itself is left as it is. */
    fun write(buffer: ByteBuffer, atMs: Double, rate: Int, channels: Int, encoding: Int) {
        val bytes = when (encoding) {
            C.ENCODING_PCM_16BIT -> 2
            C.ENCODING_PCM_24BIT -> 3
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> 4
            else -> return clear()
        }
        if (rate <= 0 || channels <= 0) return
        val frames = buffer.remaining() / (bytes * channels)
        if (frames == 0) return
        // A seek, or another song.
        if (endMs.isNaN() || abs(atMs - endMs) > 3.0) {
            lastMs = -1L
            nextMs = floor(atMs).toLong() + 1
            firstMs = nextMs
            bass = 0.0
            sumLow = 0.0
            sumHigh = 0.0
        }
        val sound = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN)
        val step = 1000.0 / rate
        val keep = exp(-2 * PI * SPLIT_HZ / rate)
        var at = buffer.position()
        for (frame in 0 until frames) {
            if (atMs + frame * step >= nextMs) {
                val slot = (nextMs % SIZE).toInt().let { if (it < 0) it + SIZE else it }
                low[slot] = sumLow
                high[slot] = sumHigh
                nextMs++
            }
            var x = 0.0
            for (channel in 0 until channels) {
                x += when (encoding) {
                    C.ENCODING_PCM_16BIT -> sound.getShort(at) / 32_768.0
                    C.ENCODING_PCM_24BIT ->
                        ((sound.get(at).toInt() and 0xFF) or ((sound.get(at + 1).toInt() and 0xFF) shl 8) or (sound.get(at + 2).toInt() shl 16)) / 8_388_608.0
                    C.ENCODING_PCM_32BIT -> sound.getInt(at) / 2_147_483_648.0
                    else -> sound.getFloat(at).toDouble()
                }
                at += bytes
            }
            x /= channels
            bass = (1 - keep) * x + keep * bass
            sumLow += bass * bass * step
            sumHigh += (x - bass) * (x - bass) * step
        }
        endMs = atMs + frames * step
        lastMs = nextMs - 1
    }

    /** How the loudness of bass and treble moves from [fromMs] on, [steps] steps of [STEP_MS]; null where it is not all there. */
    fun moves(fromMs: Long, steps: Int): Array<DoubleArray>? {
        if (!holds(fromMs, fromMs + steps * STEP_MS + WINDOW_MS)) return null
        fun of(sum: DoubleArray): DoubleArray {
            fun at(ms: Long) = sum[(ms % SIZE).toInt().let { if (it < 0) it + SIZE else it }]
            val loud = DoubleArray(steps + 1) { k ->
                val ms = fromMs + k * STEP_MS
                log10(sqrt(max(0.0, at(ms + WINDOW_MS) - at(ms)) / WINDOW_MS) + 1e-4)
            }
            return DoubleArray(steps) { loud[it + 1] - loud[it] }
        }
        return arrayOf(of(low), of(high))
    }

    companion object {
        const val STEP_MS = 5
        private const val WINDOW_MS = 20

        /** Where the bass ends: drums and voices rise at different moments, so the two are followed apart. */
        private const val SPLIT_HZ = 700.0
        private const val SIZE = 8_192

        /** What may be written over while it is being read. */
        private const val SPARE = 1_000
    }
}

/**
 * Holds a silent player's sound back on its way to the output: decoded and written into the [SoundTrail] at full
 * speed, but not handed over, until somebody has said from which place on it is to be heard.
 */
class SoundGate {
    @Volatile private var closed = false
    @Volatile private var untilMs = 0.0
    @Volatile private var fromMs = Double.NaN

    /** All that was asked for has been taken in; the decoder stands still. */
    @Volatile var waiting = false
        private set

    fun close(untilMs: Double) {
        this.untilMs = untilMs
        fromMs = Double.NaN
        waiting = false
        closed = true
    }

    fun open(fromMs: Double) {
        this.fromMs = fromMs
    }

    fun clear() {
        closed = false
        waiting = false
    }

    /** Whether this player is entered in the middle of a song. */
    val midSong: Boolean get() = closed && untilMs > 0.0

    enum class Say { THROUGH, SWALLOW, WAIT }

    /** Asked for every piece of sound, beginning at [atMs]. */
    fun ask(atMs: Double): Say {
        if (!closed) return Say.THROUGH
        val from = fromMs
        return when {
            from.isNaN() && atMs < untilMs -> Say.SWALLOW
            from.isNaN() -> Say.WAIT.also { waiting = true }
            atMs < from -> Say.SWALLOW
            else -> Say.THROUGH.also { clear() }
        }
    }
}
