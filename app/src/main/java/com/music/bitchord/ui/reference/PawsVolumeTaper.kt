package com.music.bitchord.ui.reference

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import com.music.bitchord.playback.audio.ListenerVolumePolicy
import kotlin.math.floor
import kotlin.math.pow

/**
 * How far the Volume knob is turned for a volume level, and back.
 *
 * A phone's volume steps are even in dB (about 3 dB each). Spread evenly over
 * the knob they sound bunched: little happens for most of the turn, then the
 * last quarter is suddenly loud. Here the turn follows what is heard, doubling
 * for every [DB_PER_DOUBLING] dB. That is a little more than the 10 dB the ear
 * calls twice as loud, so quiet listening keeps some room on the knob too.
 *
 * Only the knob's angle changes. The level it sets, and the number shown, stay
 * the phone's own.
 */
internal class PawsVolumeTaper(dbAt: (Float) -> Float) {
    private val turns: FloatArray = run {
        val top = dbAt(1f)
        val raw = FloatArray(POINTS + 1) { i ->
            if (i == 0) 0f else 2f.pow((dbAt(i / POINTS.toFloat()) - top) / DB_PER_DOUBLING)
        }
        // Never flat or backwards, whatever curve a phone reports, so that
        // every turn has one level.
        for (i in 1..POINTS) raw[i] = maxOf(raw[i], raw[i - 1] + 1e-4f)
        FloatArray(POINTS + 1) { raw[it] / raw[POINTS] }
    }

    fun turnFor(level: Float): Float {
        val x = level.coerceIn(0f, 1f) * POINTS
        val i = floor(x).toInt().coerceAtMost(POINTS - 1)
        return turns[i] + (turns[i + 1] - turns[i]) * (x - i)
    }

    fun levelFor(turn: Float): Float {
        val t = turn.coerceIn(0f, 1f)
        val i = (turns.indexOfFirst { it >= t }).coerceIn(1, POINTS)
        val part = (t - turns[i - 1]) / (turns[i] - turns[i - 1])
        return ((i - 1 + part) / POINTS).coerceIn(0f, 1f)
    }

    companion object {
        private const val POINTS = 60
        private const val DB_PER_DOUBLING = 15f

        /** The knob as it was: for a cast receiver, whose curve is unknown. */
        val Even = PawsVolumeTaper { level -> if (level <= 0f) -200f else DB_PER_DOUBLING * (kotlin.math.ln(level) / kotlin.math.ln(2f)) }

        fun forOutput(context: Context, exclusiveUsb: Boolean): PawsVolumeTaper {
            // The app does the cutting on an exclusive DAC, on its own curve.
            if (exclusiveUsb) return PawsVolumeTaper { ListenerVolumePolicy.offsetDb(it).toFloat() }
            val manager = context.getSystemService(AudioManager::class.java)
            val max = manager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
            val device = if (Build.VERSION.SDK_INT >= 33) {
                runCatching {
                    manager?.getAudioDevicesForAttributes(
                        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build(),
                    )?.firstOrNull()?.type
                }.getOrNull()
            } else {
                null
            } ?: AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
            val steps = FloatArray(max + 1) { index ->
                val db = if (Build.VERSION.SDK_INT >= 28) {
                    runCatching { manager?.getStreamVolumeDb(AudioManager.STREAM_MUSIC, index, device) }.getOrNull()
                } else {
                    null
                }
                db?.takeIf { it.isFinite() } ?: if (index == 0) -60f else -45f * (1f - index / max.toFloat())
            }
            // A phone with a fixed volume reports one number for every step.
            if (steps[max] - steps[1] < 6f) return PawsVolumeTaper { -45f * (1f - it) }
            return PawsVolumeTaper { level ->
                val x = level.coerceIn(0f, 1f) * max
                val i = floor(x).toInt().coerceAtMost(max - 1)
                steps[i] + (steps[i + 1] - steps[i]) * (x - i)
            }
        }
    }
}
