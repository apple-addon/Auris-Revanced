package com.music.bitchord.data.apple

/**
 * The four covers a playlist without artwork is shown by, as its card last had them. A page opened from there begins with
 * them: it was handed Apple's stand-in alone, and changed from that to an empty tile and then to the four, one by one,
 * as its songs came (2026-12-28, user: jittery).
 */
internal object MosaicLooks {
    private const val MOST = 600
    private val known = object : LinkedHashMap<String, List<String>>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?) = size > MOST
    }

    fun remember(browseId: String?, covers: List<String>) {
        if (browseId.isNullOrBlank() || covers.size < 4) return
        synchronized(known) { known[browseId] = covers }
    }

    /** A cover of its own was given to it, or taken away again. */
    fun forget(browseId: String) {
        synchronized(known) { known.remove(browseId) }
    }

    fun of(browseId: String): List<String> = synchronized(known) { known[browseId] }.orEmpty()
}
