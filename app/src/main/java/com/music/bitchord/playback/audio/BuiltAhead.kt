package com.music.bitchord.playback.audio

import java.util.concurrent.Executor

/**
 * Builds something for the audio thread on another one.
 *
 * The audio thread [ask]s and goes on with the sound; a later block [take]s
 * what is ready. Asking again before a build has started replaces it, so a
 * fast knob drag builds the newest settings and never a queue of old ones.
 * [ask], [take] and [forget] belong to one thread.
 */
internal class BuiltAhead<K : Any, V : Any>(
    private val executor: Executor,
    private val build: (K) -> V,
) {
    internal class Built<K, V>(val number: Long, val key: K, val value: V)
    private class Asked<K>(val number: Long, val key: K)

    private var number = 0L
    private var oldest = 0L
    @Volatile private var asked: Asked<K>? = null
    @Volatile private var ready: Built<K, V>? = null

    /** Build for [key], unless that is already being done. */
    fun ask(key: K) {
        if (asked?.key == key) return
        val request = Asked(++number, key)
        asked = request
        executor.execute {
            if (asked === request) ready = Built(request.number, key, build(key))
        }
    }

    /** The newest finished build, or null. Stays until [done]. */
    fun take(): Built<K, V>? = ready?.takeIf { it.number > oldest }

    /** [built] has been used. */
    fun done(built: Built<K, V>) {
        oldest = built.number
        if (asked?.number == built.number) asked = null
    }

    /** Drops everything asked for so far, finished or not. */
    fun forget() {
        oldest = number
        asked = null
        ready = null
    }
}
