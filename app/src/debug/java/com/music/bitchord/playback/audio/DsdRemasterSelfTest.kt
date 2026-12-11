package com.music.bitchord.playback.audio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Debug only: runs the real arm64 DSD remaster chain (SoX x8 + modulator)
 * on a 1 kHz tone and reports speed against real time and the demodulated
 * level/error. adb shell am broadcast -a com.music.bitchord.DSD_SELFTEST -p <pkg>
 */
class DsdRemasterSelfTest : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        Thread {
            try {
                if (intent.getStringExtra("mode") == "sox") soxSpeed() else for (multiple in intArrayOf(64, 128, 256, 512)) run(multiple)
            } catch (t: Throwable) {
                Log.e(TAG, "FAILED", t)
            } finally {
                pending.finish()
            }
        }.start()
    }

    private fun soxSpeed() {
        for (src in intArrayOf(44_100, 96_000)) for (cut in floatArrayOf(91.3f, 95f, 99.7f)) {
            val mid = if (src % 11_025 == 0) 352_800 else 384_000
            val chunk = src / 20
            val input = FloatArray(chunk * 2) { i -> (0.5 * sin(2 * PI * 1000.0 * (i / 2) / src)).toFloat() }
            val out = FloatArray((chunk * mid / src + 512) * 2)
            val res = AurisDspResampler()
            res.configure(src, mid, 2, cut, false)
            val t0 = SystemClock.elapsedRealtimeNanos()
            repeat(100) { res.process(input, chunk, out, chunk * mid / src + 512, 2) }
            val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            res.release()
            Log.i(TAG, "SoX ${src}->${mid} cut=$cut: 5s in ${"%.0f".format(ms)} ms (${"%.1f".format(5000 / ms)}x real time)")
        }
        Log.i(TAG, "DSD512 sox done")
    }

    private fun run(multiple: Int) {
        val src = 44_100
        val mid = src * 8
        val up = multiple / 8
        val seconds = 5
        val frames = src * seconds
        val amp = 0.5 // -6 dBFS
        val input = FloatArray(frames * 2) { i -> (amp * sin(2 * PI * 1000.0 * (i / 2) / src)).toFloat() }
        val res = AurisDspResampler()
        res.configure(src, mid, 2, 99.7f, false)
        val midBuf = FloatArray((frames * 8 + 4096) * 2)
        val tr = SystemClock.elapsedRealtimeNanos()
        val produced = res.process(input, frames, midBuf, frames * 8 + 4096, 2)
        val soxMs = (SystemClock.elapsedRealtimeNanos() - tr) / 1e6
        res.release()
        Log.i(TAG, "SoX 44.1k->352.8k: ${seconds}s in ${"%.0f".format(soxMs)} ms (${"%.1f".format(seconds * 1000 / soxMs)}x real time)")
        val usable = produced - produced % 8
        val h = AurisDspNative.nativeDsdCreate(2, up, 0.0)
        check(h != 0L) { "modulator create failed" }
        if (multiple == 512) {
            // Speed only, in 50 ms chunks (the demod below would need ~800 MB).
            val chunk = mid / 20
            val buf = ByteArray(chunk * up / 8 * 2)
            val t0 = SystemClock.elapsedRealtimeNanos()
            var off = 0
            var total = 0L
            while (off + chunk <= usable) {
                val part = midBuf.copyOfRange(off * 2, (off + chunk) * 2)
                total += AurisDspNative.nativeDsdProcess(h, part, chunk, buf)
                off += chunk
            }
            val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
            Log.i(TAG, "DSD512: ${"%.1f".format(off.toDouble() / mid)}s modulated in ${"%.0f".format(ms)} ms (${"%.1f".format(off.toDouble() / mid * 1000 / ms)}x real time) bytes=$total resets=${AurisDspNative.nativeDsdLoopResets(h)}")
            AurisDspNative.nativeDsdDestroy(h)
            return
        }
        val out = ByteArray(usable * up / 8 * 2)
        val t0 = SystemClock.elapsedRealtimeNanos()
        val n = AurisDspNative.nativeDsdProcess(h, midBuf, usable, out)
        val ms = (SystemClock.elapsedRealtimeNanos() - t0) / 1e6
        val resets = AurisDspNative.nativeDsdLoopResets(h)
        AurisDspNative.nativeDsdDestroy(h)
        // Demodulate channel 0: two cascaded boxcars down to ~44.1 kHz, then
        // fit the 1 kHz tone and measure what is left (CIC-limited estimate).
        val bitsPerSrc = multiple
        val dsdRate = src.toDouble() * multiple
        val count = n / 2 * 8
        val x = DoubleArray(count)
        for (i in 0 until n / 2) {
            val b = out[i * 2].toInt() and 255
            for (k in 0 until 8) x[i * 8 + k] = if ((b shr (7 - k)) and 1 == 1) 1.0 else -1.0
        }
        fun box(a: DoubleArray, w: Int): DoubleArray {
            val r = DoubleArray(a.size / w)
            for (i in r.indices) { var s = 0.0; for (k in 0 until w) s += a[i * w + k]; r[i] = s / w }
            return r
        }
        val d1 = box(x, bitsPerSrc / 4)          // 4x src
        val y = DoubleArray(d1.size - 3) { i -> (d1[i] + d1[i + 1] + d1[i + 2] + d1[i + 3]) / 4 }
        val rate = src * 4.0
        val skip = (rate * 0.5).toInt()
        var ss = 0.0; var sc = 0.0
        for (i in skip until y.size) { val t = 2 * PI * 1000.0 * i / rate; ss += y[i] * sin(t); sc += y[i] * kotlin.math.cos(t) }
        val m = y.size - skip
        val a = 2 * ss / m; val bq = 2 * sc / m
        val level = sqrt(a * a + bq * bq)
        var err = 0.0
        for (i in skip until y.size) { val t = 2 * PI * 1000.0 * i / rate; val e = y[i] - (a * sin(t) + bq * kotlin.math.cos(t)); err += e * e }
        val snr = 10 * log10((level * level / 2) / (err / m))
        Log.i(
            TAG,
            "DSD$multiple: ${seconds}s audio modulated in ${"%.0f".format(ms)} ms " +
                "(${"%.1f".format(seconds * 1000 / ms)}x real time) bytes=$n resets=$resets " +
                "level=${"%.2f".format(20 * log10(level / 0.5) )} dB re PCM FS (expect -6.02) " +
                "crudeSNR=${"%.1f".format(snr)} dB (boxcar demod, ${"%.1f".format(dsdRate / 1e6)} MHz)",
        )
    }

    private companion object { const val TAG = "DsdSelfTest" }
}
