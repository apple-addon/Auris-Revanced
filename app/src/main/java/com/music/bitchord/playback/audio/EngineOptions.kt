package com.music.bitchord.playback.audio

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.ActiveOutputProfile
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.AudioRouting
import com.music.bitchord.playback.policy.AbsoluteVolumeProbe
import com.music.bitchord.playback.policy.DvcSettings
import com.music.bitchord.playback.policy.DvcVolumePolicy
import com.music.bitchord.playback.policy.OutputRoute
import com.music.bitchord.ui.audiophile.AudiophileAudioState
import com.music.bitchord.ui.audiophile.OutputDeviceProfile
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin

/**
 * What the Audiophile settings ask of the DSP besides the equalizer itself:
 * 64-bit Pipeline, Smooth gains and the volume-control (DVC) page with each
 * output's No DVC and No Headroom Gain Reduction.
 *
 * None of these touch a song the equalizer leaves alone. They decide how a
 * boost is fitted in: at full level into the limiter, or with room made first.
 */
internal data class EngineOptions(
    val precision64: Boolean = true,
    /** Multiplies equalizer and tone boosts, 1 = as set. */
    val boostScale: Double = 1.0,
    /** How far the song may be lowered to fit a boost, dB, 0 or less. */
    val boostHeadroomDb: Double = 0.0,
    /** Lower the song by the loudness the boosts add. */
    val matchLoudness: Boolean = false,
) {
    /**
     * The level change for these boosts. [boostDb] is the most the bands can
     * add; [preampDb] the listener's own preamp, whose cut already makes room.
     */
    fun headroomDb(boostDb: Double, preampDb: Double, loudnessRiseDb: () -> Double): Double {
        if (boostDb <= 0.001) return 0.0
        if (matchLoudness) return -loudnessRiseDb().coerceIn(0.0, 24.0)
        val needed = (boostDb + preampDb).coerceAtLeast(0.0)
        return maxOf(boostHeadroomDb, -needed).coerceAtMost(0.0)
    }

    companion object {
        private const val SMOOTH_FROM = 0.7
        private const val SMOOTH_AT_MAX = 0.5

        /** Full boosts up to 70% volume, easing to half of them at the top. */
        fun smoothScale(level: Float): Double {
            val over = ((level.coerceIn(0f, 1f) - SMOOTH_FROM) / (1.0 - SMOOTH_FROM)).coerceIn(0.0, 1.0)
            return 1.0 - over * (1.0 - SMOOTH_AT_MAX)
        }

        fun from(
            state: AudiophileAudioState,
            profile: OutputDeviceProfile?,
            bluetooth: Boolean,
            level: Float,
        ): EngineOptions {
            val volume = state.directVolumeControl
            val plan = DvcVolumePolicy.plan(
                // Without "No DVC for Bluetooth Absolute Volume" a synced
                // Bluetooth device is treated like any other output.
                route = if (bluetooth && volume.noDvcForBluetoothAbsoluteVolume) {
                    OutputRoute.BLUETOOTH_A2DP
                } else {
                    OutputRoute.NON_BLUETOOTH
                },
                probe = AbsoluteVolumeProbe(
                    supported = volume.bluetoothAbsoluteVolumeEnabled,
                    enabled = volume.bluetoothAbsoluteVolumeEnabled,
                ),
                settings = DvcSettings(
                    requested = volume.dvcEnabled && profile?.noDvc != true,
                    noDvcHeadroomGainDb = if (profile?.noHeadroomGain == true) {
                        0.0
                    } else {
                        volume.noDvcHeadroomGainDb.toDouble().coerceIn(-12.0, 0.0)
                    },
                ),
            )
            return EngineOptions(
                precision64 = state.bitPerfect.pipeline64Enabled,
                boostScale = if (state.equalizer.smoothGains) smoothScale(level) else 1.0,
                boostHeadroomDb = plan.headroomGainDb,
                matchLoudness = plan.dvcActive && volume.volumeCompensationEnabled,
            )
        }

        /** The phone's media volume, 0..1, kept current by the service. */
        @Volatile
        var systemLevel: Float = 0f

        private class Memo(
            val state: AudiophileAudioState,
            val status: AudioOutputStatus.Snapshot,
            val level: Float,
            val options: EngineOptions,
        )

        @Volatile private var memo: Memo? = null

        /** The options for the output that is playing. Cheap on the audio thread. */
        fun current(): EngineOptions {
            val state = AppSettings.audiophileAudioState.value
            val status = AudioOutputStatus.current.value
            val level = when {
                !state.equalizer.smoothGains -> 0f
                status.volumeApplication == VolumeApplication.SYSTEM_MIXER -> systemLevel
                else -> AppSettings.playerVolume.value
            }
            memo?.let { if (it.state === state && it.status === status && it.level == level) return it.options }
            val options = from(
                state,
                ActiveOutputProfile.current(),
                status.routeKind == AudioRouting.Kind.BLUETOOTH,
                level,
            )
            memo = Memo(state, status, level, options)
            return options
        }
    }
}

/**
 * How much louder these bands make typical music, in dB: the mean of their
 * power over a spectrum that falls the way music's does (equal energy per
 * octave to 1 kHz, 3 dB per octave less above). Bands are the engine's own
 * rows: frequency, gain, Q, shape, channel.
 */
internal fun loudnessRiseDb(bands: List<DoubleArray>, sampleRate: Int): Double {
    var flat = 0.0
    val shaped = DoubleArray(2)
    var f = 31.5
    while (f < minOf(16_000.0, sampleRate * 0.45)) {
        // The ear hears little of the lowest octaves.
        val low = 1.0 / (1.0 + (90.0 / f).pow(2))
        val weight = low * if (f > 1_000.0) 1_000.0 / f else 1.0
        flat += weight
        for (channel in 0..1) {
            var db = 0.0
            bands.forEach { if (it[4] == 0.0 || it[4].toInt() == channel + 1) db += bandDb(it, f, sampleRate.toDouble()) }
            shaped[channel] += weight * 10.0.pow(db / 10.0)
        }
        f *= 2.0.pow(1.0 / 3.0)
    }
    return 10.0 * log10(maxOf(shaped[0], shaped[1]) / flat)
}

/** One band's level at [f], from the same formulas as the native engine. */
private fun bandDb(band: DoubleArray, f: Double, sampleRate: Double): Double {
    val shape = band[3].toInt()
    val w0 = 2.0 * PI * band[0] / sampleRate
    val c = cos(w0)
    val alpha = sin(w0) / (2.0 * band[2])
    val a = 10.0.pow(band[1] / 40.0)
    val root = 2.0 * kotlin.math.sqrt(a) * alpha
    val b: DoubleArray
    val d: DoubleArray
    when (shape) {
        0 -> {
            b = doubleArrayOf(1 + alpha * a, -2 * c, 1 - alpha * a)
            d = doubleArrayOf(1 + alpha / a, -2 * c, 1 - alpha / a)
        }
        1 -> {
            b = doubleArrayOf(a * ((a + 1) - (a - 1) * c + root), 2 * a * ((a - 1) - (a + 1) * c), a * ((a + 1) - (a - 1) * c - root))
            d = doubleArrayOf((a + 1) + (a - 1) * c + root, -2 * ((a - 1) + (a + 1) * c), (a + 1) + (a - 1) * c - root)
        }
        2 -> {
            b = doubleArrayOf(a * ((a + 1) + (a - 1) * c + root), -2 * a * ((a - 1) + (a + 1) * c), a * ((a + 1) + (a - 1) * c - root))
            d = doubleArrayOf((a + 1) - (a - 1) * c + root, 2 * ((a - 1) - (a + 1) * c), (a + 1) - (a - 1) * c - root)
        }
        3, 4, 5, 6, 7, 8 -> {
            d = doubleArrayOf(1 + alpha, -2 * c, 1 - alpha)
            val filter = when (shape) {
                3, 7 -> doubleArrayOf((1 - c) / 2, 1 - c, (1 - c) / 2)
                4, 8 -> doubleArrayOf((1 + c) / 2, -(1 + c), (1 + c) / 2)
                5 -> doubleArrayOf(alpha, 0.0, -alpha)
                else -> doubleArrayOf(1.0, -2 * c, 1.0)
            }
            b = if (shape >= 7) {
                val k = 10.0.pow(band[1] / 20.0) - 1.0
                DoubleArray(3) { d[it] + k * filter[it] }
            } else {
                filter
            }
        }
        else -> return 0.0
    }
    val w = 2.0 * PI * f / sampleRate
    fun power(x: DoubleArray): Double {
        val re = x[0] + x[1] * cos(w) + x[2] * cos(2 * w)
        val im = x[1] * sin(w) + x[2] * sin(2 * w)
        return re * re + im * im
    }
    return 10.0 * log10((power(b) / power(d)).coerceIn(1e-12, 1e12))
}
