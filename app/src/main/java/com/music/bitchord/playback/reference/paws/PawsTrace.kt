package com.music.bitchord.playback.reference.paws

import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicLong

/**
 * Single, greppable trace channel for the whole PAWS path.
 *
 * Every line is `AurisTrace: +<ms> #<seq> <area>: <message>` so a logcat capture
 * can be replayed in order without guessing which tag or thread produced it.
 * Hot audio paths must call [throttled] instead of [event] for per-block data.
 */
object PawsTrace {
    const val TAG = "AurisTrace"

    private val bootMs = SystemClock.elapsedRealtime()
    private val sequence = AtomicLong(0)
    private val lastThrottle = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun event(area: String, message: String) {
        Log.i(TAG, line(area, message))
    }

    fun warn(area: String, message: String) {
        Log.w(TAG, line(area, message))
    }

    fun error(area: String, message: String, throwable: Throwable? = null) {
        if (throwable == null) {
            Log.e(TAG, line(area, message))
        } else {
            Log.e(TAG, line(area, message), throwable)
        }
    }

    /**
     * Emits at most one line per [intervalMs] for [key]. Returns true when the
     * caller should also emit a normal event (the first call always does).
     */
    fun throttled(key: String, intervalMs: Long): Boolean {
        val now = SystemClock.elapsedRealtime()
        val previous = lastThrottle.put(key, now) ?: return true
        return now - previous >= intervalMs
    }

    /** First [limit] bytes as lowercase hex, without changing the buffer position. */
    fun hex(buffer: ByteBuffer, limit: Int = 96): String {
        val position = buffer.position()
        val end = minOf(buffer.limit(), limit)
        val bytes = ByteArray(end)
        buffer.position(0)
        buffer.get(bytes)
        buffer.position(position)
        return bytes.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }

    fun hex(array: IntArray, limit: Int = 24): String =
        array.take(limit).joinToString(",") { "0x%08x".format(it) }

    fun hex(array: ByteArray, limit: Int = 96): String =
        array.take(limit).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    fun bands(bands: List<PawsEqBand>): String = bands.joinToString("; ") { band ->
        "f=${band.frequencyHz} g=${"%.2f".format(band.gainDb)} q=${"%.2f".format(band.q)} " +
            "t=${band.type} on=${band.enabled} par=${band.parametric}"
    }

    fun samples(values: FloatArray, limit: Int = 12): String =
        values.take(limit).joinToString(",") { "%.4f".format(it) }

    private fun line(area: String, message: String): String =
        "+${SystemClock.elapsedRealtime() - bootMs}ms #${sequence.incrementAndGet()} $area: $message"
}
