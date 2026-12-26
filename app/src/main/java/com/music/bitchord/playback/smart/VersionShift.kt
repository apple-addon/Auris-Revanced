package com.music.bitchord.playback.smart

import android.media.MediaDataSource
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.sources.SourceRegistry
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How much later the same sound comes in the Dolby Atmos version of a song than in the stereo one, in ms.
 *
 * Measured on 20 songs (2026-12-26): from -211 to +412 ms, and the same from a song's first bar to its last. Apple
 * names it in its lyric file (`<audio lyricOffset role="spatial">`), to about 20 ms; a second and a half of the
 * sound itself gives the rest, to about 3 ms.
 */
internal object VersionShift {
    /** [sure] is false where nothing was heard that fits: the two may be a few hundredths apart. */
    data class Found(val ms: Long, val sure: Boolean)

    private const val TAG = "VersionShift"
    private const val MOST = 3_000
    private val named = ConcurrentHashMap<String, Int>()
    private val heard = ConcurrentHashMap<String, Int>()

    private val _lyrics = MutableStateFlow(0)

    /** What the lyrics, timed to the stereo release, are late by in the version that plays. */
    val lyrics: StateFlow<Int> = _lyrics.asStateFlow()
    @Volatile private var playingId: String? = null
    @Volatile private var playingDolby = false

    private fun keyOf(mediaId: String) = SourceRegistry.parseTrackKey(mediaId)?.second ?: mediaId

    /** Apple's own word on it, or null while the song's lyrics have not been read. */
    fun named(mediaId: String): Int? = named[keyOf(mediaId)]

    fun heard(mediaId: String): Int? = heard[keyOf(mediaId)]

    /** Whatever is known, for the stereo version's time [toDolby] or back; 0 when nothing is. */
    fun expected(mediaId: String, toDolby: Boolean): Long =
        (heard(mediaId) ?: named(mediaId) ?: 0).let { if (toDolby) it else -it }.toLong()

    fun nowPlaying(mediaId: String?, dolby: Boolean) {
        playingId = mediaId
        playingDolby = dolby
        publish()
    }

    private fun publish() {
        _lyrics.value = playingId?.takeIf { playingDolby }?.let { heard(it) ?: named(it) } ?: 0
    }

    /** Reads it from Apple's lyric file; a file that does not name it is of a song whose versions are level. */
    fun note(mediaId: String, songId: String, ttml: String) {
        val ms = read(ttml)
        if (named.size > MOST) named.clear()
        named[songId] = ms
        named[keyOf(mediaId)] = ms
        publish()
    }

    internal fun read(ttml: String): Int {
        val audio = AUDIO.findAll(ttml).map { it.value }.firstOrNull { it.contains("\"spatial\"") } ?: return 0
        val seconds = OFFSET.find(audio)?.groupValues?.get(1)?.toDoubleOrNull() ?: return 0
        return (seconds * 1000).roundToInt().takeIf { abs(it) < 5_000 } ?: 0
    }

    private val AUDIO = Regex("<audio\\b[^>]*>")
    private val OFFSET = Regex("lyricOffset=\"(-?[0-9.]+)\"")

    private const val LISTEN_S = 1.5
    /** The extractor begins at the nearest block of the file, which may lie a little after the place asked for. */
    private const val MARGIN_S = 0.12
    /** Apple's word is within 20 ms, a song it says nothing about within 30. */
    private const val NEAR_MS = 120
    private const val FAR_MS = 600

    /**
     * Listens to both versions from [fromMs] on. [from] is what plays, [to] what is wanted; the answer is for
     * going from the one to the other.
     */
    suspend fun listen(mediaId: String, from: MediaDataSource, to: MediaDataSource, fromMs: Long, toDolby: Boolean): Found? = coroutineScope {
        val told = named(mediaId)
        val expected = expected(mediaId, toDolby).toInt()
        val radius = if (told != null) NEAR_MS else FAR_MS
        val start = (fromMs + radius) / 1000.0 + MARGIN_S
        val began = System.nanoTime()
        fun since() = (System.nanoTime() - began) / 1_000_000
        val a = async(Dispatchers.IO) { decode(from, start - MARGIN_S, start + LISTEN_S + MARGIN_S) }
        val b = async(Dispatchers.IO) {
            decode(to, start + (expected - radius) / 1000.0 - MARGIN_S, start + LISTEN_S + (expected + radius) / 1000.0 + MARGIN_S)
        }
        val here = a.await()
        val hereMs = since()
        val there = b.await()
        val thereMs = since()
        val match = if (here == null || there == null) null else match(here, there, start, LISTEN_S, expected, radius)
        TrackLog.d(
            TAG,
            "Apple names ${told ?: "nothing"}, heard ${match?.let { "${it.ms} ms (${it.fit}, next ${it.next})" } ?: "nothing that fits"}; " +
                "own ${here?.samples?.size ?: "unread"} at ${hereMs}ms, other ${there?.samples?.size ?: "unread"} at ${thereMs}ms, compared at ${since()}ms",
            about = mediaId,
        )
        if (match == null || !match.convinces) return@coroutineScope null
        if (heard.size > MOST) heard.clear()
        heard[keyOf(mediaId)] = if (toDolby) match.ms else -match.ms
        publish()
        Found(match.ms.toLong(), sure = true)
    }

    /** Mono sound and where it begins, in seconds of its file. */
    internal class Sound(val samples: FloatArray, val rate: Double, val at: Double)

    private fun decode(source: MediaDataSource, from: Double, to: Double): Sound? =
        AudioDecoder.decodeRegion(source, from.coerceAtLeast(0.0), to)?.let { (pcm, at) ->
            Sound(pcm.samples, pcm.sampleRate.toDouble(), at).takeIf { pcm.samples.isNotEmpty() }
        }

    internal class Match(val ms: Int, val fit: Double, val next: Double) {
        val convinces get() = fit >= 0.25 && fit - next >= 0.05
    }

    private const val HOP_MS = 5
    private const val WINDOW_MS = 20
    /** Where the bass ends: drums and voices rise at different moments, so the two are followed apart. */
    private const val SPLIT_HZ = 700.0

    /**
     * Where the [seconds] of [here] from [start] on are found in [there], within [radius] ms of [expected]. By how
     * the loudness of bass and treble rises and falls: the two mixes share no waveform, but every note begins in both.
     */
    internal fun match(here: Sound, there: Sound, start: Double, seconds: Double, expected: Int, radius: Int): Match? {
        val firstMs = (expected - radius).toDouble()
        val a = edges(here, start, seconds) ?: return null
        val b = edges(there, start + firstMs / 1000, seconds + 2 * radius / 1000.0) ?: return null
        val n = a[0].size
        val places = b[0].size - n
        if (n < 100 || places < 3) return null
        val fits = DoubleArray(places + 1)
        val quiet = DoubleArray(2) { band -> a[band].average() }
        var own = 0.0
        for (band in 0..1) for (v in a[band]) own += (v - quiet[band]).let { it * it }
        for (k in 0..places) {
            var cross = 0.0
            var other = 0.0
            for (band in 0..1) {
                var sum = 0.0
                for (i in 0 until n) sum += b[band][k + i]
                val mean = sum / n
                for (i in 0 until n) {
                    val v = b[band][k + i] - mean
                    cross += (a[band][i] - quiet[band]) * v
                    other += v * v
                }
            }
            fits[k] = cross / sqrt(own * other + 1e-12)
        }
        val best = fits.indices.maxBy { fits[it] }
        if (best == 0 || best == places) return null
        val next = fits.filterIndexed { k, _ -> abs(k - best) > 6 }.maxOrNull() ?: 0.0
        val (before, top, after) = Triple(fits[best - 1], fits[best], fits[best + 1])
        val between = (before - after) / (2 * (before - 2 * top + after) - 1e-12)
        return Match((firstMs + (best + between) * HOP_MS).roundToInt(), top, next)
    }

    /** How the loudness of the low and of the high half moves, step by step, over [seconds] from [start]. */
    private fun edges(sound: Sound, start: Double, seconds: Double): Array<DoubleArray>? {
        val first = ((start - sound.at) * sound.rate).roundToInt()
        val steps = (seconds * 1000 / HOP_MS).toInt() - WINDOW_MS / HOP_MS
        val window = (sound.rate * WINDOW_MS / 1000).toInt()
        fun step(k: Int) = first + (k * sound.rate * HOP_MS / 1000).roundToInt()
        if (first < 0 || step(steps) + window > sound.samples.size) return null
        val low = DoubleArray(step(steps) + window - first + 1)
        val high = DoubleArray(low.size)
        val keep = exp(-2 * PI * SPLIT_HZ / sound.rate)
        var y = 0.0
        for (i in 0 until low.size - 1) {
            val x = sound.samples[first + i].toDouble()
            y = (1 - keep) * x + keep * y
            low[i + 1] = low[i] + y * y
            high[i + 1] = high[i] + (x - y) * (x - y)
        }
        fun moves(sum: DoubleArray): DoubleArray {
            val loud = DoubleArray(steps + 1) { k -> (step(k) - first).let { log10(sqrt((sum[it + window] - sum[it]) / window) + 1e-4) } }
            return DoubleArray(steps) { loud[it + 1] - loud[it] }
        }
        return arrayOf(moves(low), moves(high))
    }
}
