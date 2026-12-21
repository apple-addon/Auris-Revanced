package com.music.bitchord.data.presence

import org.json.JSONArray
import org.json.JSONObject

/** One song as the server is told about it. */
data class PresenceSong(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val artwork: String = "",
)

/** What the decoder measured, never what a source promised. */
data class PresenceAudio(
    val quality: String,
    val variant: String,
    val codec: String = "",
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val channels: Int = 0,
    val bitrateKbps: Int = 0,
)

/**
 * Works out what was really heard, for [PlaybackPresence] to report.
 *
 * Heard time is the clock time between updates while playing, so seeking and
 * pausing cannot add to it. Every call says what is true right now; the ledger
 * finds out by itself when one play ends and the next begins.
 *
 * Not thread-safe: [PlaybackPresence] holds its own lock around it.
 */
class PlayLedger(private val newId: () -> String) {

    private class Play(
        val id: String,
        val key: String,
        val song: PresenceSong,
        val startedAt: Long,
    ) {
        var heardMs = 0L
        var durationMs = 0L
        var audio: PresenceAudio? = null
    }

    private var play: Play? = null
    private var playing = false
    private var positionMs = 0L
    private var speed = 1f
    private var updatedAt = 0L
    private var creditedTo = 0L
    private val finished = ArrayList<JSONObject>()

    val hasPlay: Boolean get() = play != null
    val finishedCount: Int get() = finished.size

    /**
     * [now] only ever moves forward and measures time heard; [wall] is the
     * clock, and dates a play. Returns whether the server should hear of it now
     * rather than at the next routine report.
     */
    fun update(
        key: String,
        song: PresenceSong,
        positionMs: Long,
        durationMs: Long,
        playing: Boolean,
        audio: PresenceAudio?,
        speed: Float,
        again: Boolean,
        now: Long,
        wall: Long,
    ): Boolean {
        credit(now)
        var news = this.playing != playing
        // A repeat is a new play; a second callback for the same start is not.
        if (play?.key != key || (again && play!!.heardMs >= MIN_HEARD_MS)) {
            close()
            play = Play(newId(), key, song, wall)
            news = true
        }
        val current = play!!
        if (durationMs > 0) current.durationMs = durationMs
        if (audio != null && audio != current.audio) {
            if (audio.quality != current.audio?.quality) news = true
            current.audio = audio
        }
        this.playing = playing
        this.positionMs = positionMs.coerceAtLeast(0L)
        this.speed = speed
        updatedAt = now
        return news
    }

    /** Nothing is playing any more. Returns whether anything was. */
    fun stop(now: Long): Boolean {
        credit(now)
        val was = play != null
        close()
        playing = false
        return was
    }

    fun clear() {
        play = null
        playing = false
        finished.clear()
    }

    /** The body of one report. */
    fun report(now: Long, wall: Long): JSONObject = JSONObject().apply {
        credit(now)
        val current = play
        put("state", if (current == null) "stopped" else if (playing) "playing" else "paused")
        if (current != null) {
            val moved = if (playing) ((now - updatedAt).coerceIn(0L, MAX_STEP_MS) * speed).toLong() else 0L
            put("now", json(current).put("age", age(current.startedAt, wall)).put("position", (positionMs + moved) / 1000.0))
        }
        put("done", JSONArray().also { list ->
            finished.take(MAX_PER_REPORT).forEach { item ->
                list.put(JSONObject(item.toString()).put("age", age(item.getLong(STARTED), wall)))
            }
        })
    }

    /** The first [count] finished plays arrived. */
    fun delivered(count: Int) {
        repeat(minOf(count, finished.size)) { finished.removeAt(0) }
    }

    /** Finished plays still to be sent, to survive the app being closed. */
    fun save(): String = JSONArray().also { list -> finished.forEach(list::put) }.toString()

    fun restore(saved: String) {
        val list = runCatching { JSONArray(saved) }.getOrNull() ?: return
        val kept = (0 until list.length()).mapNotNull(list::optJSONObject).filter { it.has(STARTED) }
        finished.addAll(0, kept)
    }

    private fun credit(now: Long) {
        if (playing) play?.let { it.heardMs += (now - creditedTo).coerceIn(0L, MAX_STEP_MS) }
        creditedTo = now
    }

    private fun close() {
        val ended = play ?: return
        play = null
        if (ended.heardMs < MIN_HEARD_MS) return
        finished.add(json(ended).put(STARTED, ended.startedAt))
        while (finished.size > MAX_KEPT) finished.removeAt(0)
    }

    private fun age(startedAt: Long, wall: Long): Double = (wall - startedAt).coerceAtLeast(0L) / 1000.0

    private fun json(play: Play): JSONObject = JSONObject().apply {
        put("id", play.id)
        put("song_id", play.song.id)
        put("title", play.song.title)
        put("artist", play.song.artist)
        put("album", play.song.album)
        put("artwork", play.song.artwork)
        put("duration", play.durationMs / 1000.0)
        put("heard", play.heardMs / 1000.0)
        put("speed", speed.toDouble())
        play.audio?.let {
            put("quality", it.quality)
            put("variant", it.variant)
            put("codec", it.codec)
            put("sample_rate", it.sampleRateHz)
            put("bit_depth", it.bitDepth)
            put("channels", it.channels)
            put("bitrate", it.bitrateKbps * 1000)
        }
    }

    companion object {
        /** Passed sooner than this, a song was never really played. */
        const val MIN_HEARD_MS = 5_000L

        /** A shade over the player's sampler, which ticks while audio comes out. */
        const val MAX_STEP_MS = 8_000L
        const val MAX_PER_REPORT = 50
        private const val MAX_KEPT = 300
        private const val STARTED = "started"
    }
}
