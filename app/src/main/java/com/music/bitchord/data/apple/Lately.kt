package com.music.bitchord.data.apple

import android.os.SystemClock

/** The [most] newest answers, for [forMs] each. */
internal class Lately<T : Any>(private val most: Int, private val forMs: Long) {
    private class Kept<T>(val answer: T, val at: Long)

    private val kept = object : LinkedHashMap<String, Kept<T>>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, Kept<T>>) = size > most
    }

    @Synchronized
    fun of(key: String, now: Long = SystemClock.elapsedRealtime()): T? =
        kept[key]?.let { found -> if (now - found.at < forMs) found.answer else null.also { kept.remove(key) } }

    @Synchronized
    fun keep(key: String, answer: T, now: Long = SystemClock.elapsedRealtime()) {
        kept[key] = Kept(answer, now)
    }
}
