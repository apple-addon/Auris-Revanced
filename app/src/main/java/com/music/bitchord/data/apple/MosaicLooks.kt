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

    /**
     * The four covers a row shows. An answer that came without them (a slot that is just waking up leaves them out) does not
     * take them away: the tile changed to Apple's drawn cover and back (S22, 30 Dec 2026). A playlist with a cover of its own
     * has none.
     */
    fun stay(browseId: String?, covers: List<String>, art: String?): List<String> {
        remember(browseId, covers)
        if (covers.isNotEmpty() || browseId.isNullOrBlank()) return covers
        return if (art.isNullOrBlank() || DRAWN in art) of(browseId) else covers
    }

    /** In the address of every cover Apple draws itself. */
    private const val DRAWN = "/image/thumb/gen/"

    /** A cover of its own was given to it, or taken away again. */
    fun forget(browseId: String) {
        synchronized(known) { known.remove(browseId) }
    }

    fun of(browseId: String): List<String> = synchronized(known) { known[browseId] }.orEmpty()
}
