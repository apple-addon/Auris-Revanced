package com.music.bitchord.playback.audio

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.ForwardingAudioOutput
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin

/**
 * Debug builds only: logs how loud each octave is in the PCM Android accepted
 * for the speaker, twice a second. Levels only; no sound is kept, unless the
 * audio lab asks for a stretch of it to compare with its own test file.
 */
@OptIn(UnstableApi::class)
internal class OutputMeter(
    output: AudioOutput,
    private val encoding: Int,
    private val channels: Int,
    private val rate: Int,
    private val delegateName: String = output.javaClass.simpleName,
) : ForwardingAudioOutput(output) {
    private val b0 = DoubleArray(CENTRES.size)
    private val a1 = DoubleArray(CENTRES.size)
    private val a2 = DoubleArray(CENTRES.size)
    private val z1 = DoubleArray(CENTRES.size)
    private val z2 = DoubleArray(CENTRES.size)
    private val power = DoubleArray(CENTRES.size)
    private var total = 0.0
    private var peak = 0.0
    private var frames = 0

    init {
        CENTRES.forEachIndexed { i, f ->
            val w = 2 * PI * f / rate
            val alpha = sin(w) / (2 * 1.41)
            b0[i] = alpha / (1 + alpha)
            a1[i] = -2 * cos(w) / (1 + alpha)
            a2[i] = (1 - alpha) / (1 + alpha)
        }
    }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        val view = buffer.duplicate().order(ByteOrder.nativeOrder())
        val from = buffer.position()
        val done = super.write(buffer, encodedAccessUnitCount, presentationTimeUs)
        capture?.let { c ->
            val n = minOf(buffer.position() - from, c.room.remaining())
            if (n > 0 && c.encoding.let { it == 0 || it == encoding }) {
                c.encoding = encoding
                c.rate = rate
                c.output = delegateName
                c.room.put(view.duplicate().apply { position(from); limit(from + n) })
            }
        }
        val bytes = if (encoding == C.ENCODING_PCM_FLOAT) 4 else if (encoding == C.ENCODING_PCM_16BIT) 2 else return done
        var at = from
        while (at + bytes * channels <= buffer.position()) {
            var x = 0.0
            for (c in 0 until channels) {
                val s = if (bytes == 4) view.getFloat(at).toDouble() else view.getShort(at) / 32768.0
                if (kotlin.math.abs(s) > peak) peak = kotlin.math.abs(s)
                x += s / channels
                at += bytes
            }
            add(x)
        }
        return done
    }

    private fun add(x: Double) {
        total += x * x
        for (i in CENTRES.indices) {
            val y = b0[i] * x + z1[i]
            z1[i] = z2[i] - a1[i] * y
            z2[i] = -b0[i] * x - a2[i] * y
            power[i] += y * y
        }
        if (++frames < rate / 2) return
        Log.i("OUTPUT_METER", "%.2f %.2f ".format(db(total / frames), 20 * log10(peak + 1e-9)) + power.joinToString(" ") { "%.2f".format(db(it / frames)) })
        power.fill(0.0)
        total = 0.0
        peak = 0.0
        frames = 0
    }

    private fun db(p: Double) = 10 * log10(p + 1e-12)

    /** A stretch of what the output accepted, for the audio lab. */
    class Capture(bytes: Int) {
        val room: ByteBuffer = ByteBuffer.allocate(bytes)
        @Volatile var encoding = 0
        @Volatile var rate = 0
        @Volatile var output = ""
    }

    companion object {
        @Volatile var capture: Capture? = null
        private val CENTRES = doubleArrayOf(62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0)
    }
}
