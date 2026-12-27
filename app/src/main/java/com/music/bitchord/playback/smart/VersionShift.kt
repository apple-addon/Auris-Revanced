package com.music.bitchord.playback.smart

import com.music.bitchord.data.sources.SourceRegistry
import com.music.bitchord.playback.audio.SoundTrail
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * How much later the same sound comes in the Dolby Atmos version of a song than in the stereo one, in ms.
 *
 * In the files it is -211 to +412 ms (20 songs, 2026-12-26), the same from a song's first bar to its last, and
 * Apple names it in its lyric file (`<audio lyricOffset role="spatial">`) to about 20 ms. What comes out of a
 * phone's Dolby decoder is up to 0.3 s off its own word besides, another amount after every seek (POCO, recorded):
 * so the sound of both players is compared, see [compare].
 */
internal object VersionShift {
    private const val MOST = 3_000
    private val named = ConcurrentHashMap<String, Int>()

    /** As found when this song went over to Dolby; its lyrics follow it. */
    @Volatile private var found: Pair<String, Int>? = null
    private val _lyrics = MutableStateFlow(0)

    /** What the lyrics, timed to the stereo release, are late by in the version that plays. */
    val lyrics: StateFlow<Int> = _lyrics.asStateFlow()
    @Volatile private var playingId: String? = null
    @Volatile private var playingDolby = false

    private fun keyOf(mediaId: String) = SourceRegistry.parseTrackKey(mediaId)?.second ?: mediaId

    /** Apple's own word on it, or null while the song's lyrics have not been read. */
    fun named(mediaId: String): Int? = named[keyOf(mediaId)]

    /** What this phone's Dolby decoder adds to Apple's word, as last heard: some 50 ms on the POCO. */
    private val added = ArrayDeque<Int>()

    /** Where to look for it, going to the Dolby version or back: Apple's word, and what this phone adds to it. */
    fun expected(mediaId: String, toDolby: Boolean): Long = synchronized(added) {
        val ms = (named(mediaId) ?: 0) + if (added.isEmpty()) 0 else added.sorted()[added.size / 2]
        (if (toDolby) ms else -ms).toLong()
    }

    /** [ms] was heard on the way to the Dolby version, or back. */
    fun learn(mediaId: String, ms: Int, toDolby: Boolean) = synchronized(added) {
        val apple = named(mediaId) ?: return@synchronized
        added.addLast((if (toDolby) ms else -ms) - apple)
        if (added.size > 5) added.removeFirst()
    }

    fun nowPlaying(mediaId: String?, dolby: Boolean) {
        playingId = mediaId
        playingDolby = dolby
        publish()
    }

    fun wentToDolby(mediaId: String, ms: Int) {
        found = mediaId to ms
        publish()
    }

    private fun publish() {
        val id = playingId
        _lyrics.value = if (id == null || !playingDolby) 0 else found?.takeIf { it.first == id }?.second ?: named(id) ?: 0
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

    class Match(val ms: Int, val fit: Double, val next: Double) {
        val convinces get() = fit >= 0.25 && fit - next >= 0.05
    }

    /**
     * Where the [seconds] of [here] from [fromMs] on are found in [there], within [radius] ms of [expected]: how
     * much later, by what the two decoders say. Null where one of them does not hold enough of it.
     */
    fun compare(here: SoundTrail, there: SoundTrail, fromMs: Long, lengthMs: Int, expected: Int, radius: Int): Match? {
        val steps = lengthMs / SoundTrail.STEP_MS
        val a = here.moves(fromMs, steps) ?: return null
        val b = there.moves(fromMs + expected - radius, steps + 2 * radius / SoundTrail.STEP_MS) ?: return null
        val n = a[0].size
        val places = b[0].size - n
        if (n < 100 || places < 3) return null
        val fits = DoubleArray(places + 1)
        val mean = DoubleArray(2) { a[it].average() }
        var own = 0.0
        for (band in 0..1) for (v in a[band]) own += (v - mean[band]).let { it * it }
        for (k in 0..places) {
            var cross = 0.0
            var other = 0.0
            for (band in 0..1) {
                var sum = 0.0
                for (i in 0 until n) sum += b[band][k + i]
                val level = sum / n
                for (i in 0 until n) {
                    val v = b[band][k + i] - level
                    cross += (a[band][i] - mean[band]) * v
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
        return Match((expected - radius + (best + between) * SoundTrail.STEP_MS).roundToInt(), top, next)
    }
}
